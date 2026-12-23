package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.token.TokenService;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

class AdminMemberRoleIntegrationTest extends JwtHttpSupport {

    private static final String GRANT = "{\"role\":\"ADMIN\",\"expectedRoleVersion\":0}";
    private static final String REVOKE = "{\"role\":\"MEMBER\",\"expectedRoleVersion\":1}";

    @Autowired TokenService tokens;

    @Test
    void existingBearerGainsAndLosesAdminAccessWithoutSigningOut() throws Exception {
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        jdbc.update("UPDATE members SET role='MASTER'");
        long target = target();
        String other = tokens.refresh(tokens.startLogin(target).getTokenValue()).accessToken().getTokenValue();
        error(list(other), 403, "AUTH-002");

        var grant = patchRole(target, GRANT, csrf, access);
        assertThat(grant.statusCode()).isEqualTo(200);
        assertThat(body(grant).path("data")).isEqualTo(json.readTree("""
                {"memberId":"%d","previousRole":"MEMBER","role":"ADMIN","roleVersion":1,"changed":true}
                """.formatted(target)));
        var allowed = list(other);
        assertThat(allowed.statusCode()).isEqualTo(200);
        assertThat(body(allowed).at("/data/content/0/roleVersion").asLong()).isOne();
        assertThat(body(allowed).at("/data/summary/adminCount").asInt()).isEqualTo(2);

        var demotion = patchRole(target, REVOKE, csrf, access);
        assertThat(demotion.statusCode()).isEqualTo(200);
        assertThat(body(demotion).path("data")).isEqualTo(json.readTree("""
                {"memberId":"%d","previousRole":"ADMIN","role":"MEMBER","roleVersion":2,"changed":true}
                """.formatted(target)));
        error(list(other), 403, "AUTH-002");
        error(patchRole(target, GRANT, csrf, other), 403, "AUTH-002");
        var me = me(other);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(body(me).at("/data/role").asString()).isEqualTo("MEMBER");
        assertThat(body(list(access)).at("/data/summary/adminCount").asInt()).isOne();
        assertThat(historyCount()).isEqualTo(2);
    }

    @Test
    void rejectsUnauthenticatedRequestsCsrfFailuresAndProtectedTargets() throws Exception {
        error(patchRole(1, GRANT, csrf(), null), 401, "AUTH-001");
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        long actor = members.findAll().get(0).getId();
        long target = target();
        error(patchRole(target, GRANT, csrf, access), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN' WHERE id=?", actor);
        error(patchRole(target, GRANT, null, access), 403, "AUTH-005");
        error(patchRole(target, GRANT, "invalid", access), 403, "AUTH-005");
        error(patchRole(target, GRANT, csrf, "invalid"), 401, "AUTH-007");
        error(patchRole(actor, GRANT, csrf, access), 403, "MEMBER-002");
        error(patchRole(0, GRANT, csrf, access), 400, "COMMON-001");
        error(patchRole(Long.MAX_VALUE, GRANT, csrf, access), 404, "MEMBER-001");
        jdbc.update("UPDATE members SET role='MASTER' WHERE id=?", target);
        error(patchRole(target, GRANT, csrf, access), 403, "MEMBER-003");
        jdbc.update("UPDATE members SET role='MEMBER', status='BLOCKED' WHERE id=?", target);
        error(patchRole(target, GRANT, csrf, access), 409, "MEMBER-005");
        jdbc.update("UPDATE members SET status='BLOCKED' WHERE id=?", actor);
        error(patchRole(target, GRANT, csrf, access), 403, "AUTH-004");
        assertThat(historyCount()).isZero();
    }

    @Test
    void acceptsSameRoleWithoutWritingAndRejectsStaleConfirmations() throws Exception {
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        jdbc.update("UPDATE members SET role='ADMIN'");
        long target = target();
        var result = patchRole(target, "{\"role\":\"MEMBER\",\"expectedRoleVersion\":0}", csrf, access);
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(body(result).at("/data/changed").asBoolean()).isFalse();
        assertThat(body(result).at("/data/roleVersion").asLong()).isZero();
        assertThat(historyCount()).isZero();
        assertThat(patchRole(target, GRANT, csrf, access).statusCode()).isEqualTo(200);
        error(patchRole(target, GRANT, csrf, access), 409, "MEMBER-004");
        assertThat(historyCount()).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"role\":\"ADMIN\"}", "{\"expectedRoleVersion\":0}",
            "{\"role\":\"MASTER\",\"expectedRoleVersion\":0}", "{\"role\":1,\"expectedRoleVersion\":0}",
            "{\"role\":\"ADMIN\",\"expectedRoleVersion\":-1}", "{\"role\":\"ADMIN\",\"expectedRoleVersion\":0.5}",
            "{\"role\":\"ADMIN\",\"expectedRoleVersion\":\"0\"}",
            "{\"role\":\"ADMIN\",\"expectedRoleVersion\":9223372036854775808}"})
    void malformedBodyDoesNotChangePermissions(String invalid) throws Exception {
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        jdbc.update("UPDATE members SET role='ADMIN'");
        long target = target();
        error(patchRole(target, invalid, csrf, access), 400, "COMMON-001");
        assertThat(historyCount()).isZero();
    }

    private HttpResponse<String> list(String access) throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/admin/members?keyword=target"))
                .header("Authorization", "Bearer " + access).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private long target() {
        return logins.login(new GoogleProfile("target", "target@example.test", "회원")).getId();
    }

    private long historyCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member_role_histories", Long.class);
    }
}
