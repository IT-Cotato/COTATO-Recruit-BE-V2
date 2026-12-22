package com.cotato.recruit.domain.auth.token;

import static com.cotato.recruit.global.exception.ErrorCode.AUTH_LOGIN_REVOKED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_REFRESH_REUSED;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.token.TokenService.TokenPair;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;

class TokenRotationConcurrencyTest extends TokenIntegrationSupport {

    @RepeatedTest(3)
    void onlyOneExchangeWinsAndReplayRevokesEvenTheWinner(RepetitionInfo repetition) throws Exception {
        String original = tokens.startLogin(newMember()).getTokenValue();
        List<Attempt> attempts = race(original, 8, false);
        var success = attempts.stream().filter(a -> a.pair() != null).toList();
        long reused = attempts.stream().filter(a -> a.error() == AUTH_REFRESH_REUSED).count();
        long revoked = attempts.stream().filter(a -> a.error() == AUTH_LOGIN_REVOKED).count();
        System.out.printf("ROTATION_SAMPLE run=%d requests=%d success=%d reused=%d revoked=%d%n",
                repetition.getCurrentRepetition(), attempts.size(), success.size(), reused, revoked);

        assertThat(success).hasSize(1);
        assertThat(reused).isEqualTo(1);
        assertThat(revoked).isEqualTo(6);
        assertRevoked(success.get(0).pair());
    }

    @RepeatedTest(3)
    void concurrentLogoutNeverLeavesAnActiveLogin(RepetitionInfo repetition) throws Exception {
        String original = tokens.startLogin(newMember()).getTokenValue();
        var attempts = race(original, 2, true);
        var refresh = attempts.get(0);
        var logout = attempts.get(1);
        assertThat(logout.error()).isNull();
        if (refresh.pair() != null) {
            assertRevoked(refresh.pair());
        } else {
            assertThat(refresh.error()).isEqualTo(AUTH_LOGIN_REVOKED);
        }
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.refresh(original));
        System.out.printf("LOGOUT_SAMPLE run=%d exchanged=%d active=0%n",
                repetition.getCurrentRepetition(), refresh.pair() == null ? 0 : 1);
    }

    @Test
    void logoutThatArrivesAfterRotationStillClosesThatLogin() {
        String original = tokens.startLogin(newMember()).getTokenValue();
        var exchanged = tokens.refresh(original);
        tokens.logout(original);
        assertRevoked(exchanged);
    }

    private void assertRevoked(TokenPair pair) {
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.authenticate(pair.accessToken().getTokenValue()));
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.refresh(pair.refreshToken().getTokenValue()));
    }

    private List<Attempt> race(String raw, int count, boolean logoutLastWorker) throws Exception {
        var start = new CyclicBarrier(count);
        var pool = Executors.newFixedThreadPool(count);
        try {
            var futures = new ArrayList<Future<Attempt>>();
            for (int i = 0; i < count; i++) {
                boolean logout = logoutLastWorker && i == count - 1;
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    try {
                        if (!logout) return new Attempt(tokens.refresh(raw), null);
                        tokens.logout(raw);
                        return new Attempt(null, null);
                    } catch (RecruitException ex) {
                        return new Attempt(null, ex.getErrorCode());
                    }
                }));
            }
            var results = new ArrayList<Attempt>();
            for (var future : futures) results.add(future.get(15, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    private record Attempt(TokenPair pair, ErrorCode error) {}
}
