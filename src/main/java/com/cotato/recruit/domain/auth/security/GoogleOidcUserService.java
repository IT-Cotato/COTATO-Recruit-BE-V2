package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.Collection;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

@Component
@RequiredArgsConstructor
public class GoogleOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService delegate = new OidcUserService();
    private final MemberLoginService memberLoginService;

    @Override
    public OidcUser loadUser(OidcUserRequest request) {
        OidcUser user = delegate.loadUser(request);
        if (!Boolean.TRUE.equals(user.getEmailVerified())) throw failure("invalid_google_profile");
        try {
            var member = memberLoginService.login(new GoogleProfile(user.getSubject(), user.getEmail(),
                    user.getFullName()));
            return new GoogleMemberUser(user, member.getId());
        } catch (IllegalArgumentException exception) {
            throw failure("invalid_google_profile");
        } catch (RecruitException exception) {
            throw failure("account_blocked");
        } catch (DataAccessException | TransactionException exception) {
            throw failure("authentication_service_error");
        }
    }

    private OAuth2AuthenticationException failure(String code) {
        // 외부 응답·DB 예외에는 토큰이나 개인정보가 포함될 수 있어 오류 코드만 전달한다.
        return new OAuth2AuthenticationException(new OAuth2Error(code));
    }

    record GoogleMemberUser(OidcUser delegate, long memberId) implements OidcUser {
        @Override public Map<String, Object> getClaims() { return delegate.getClaims(); }
        @Override public OidcUserInfo getUserInfo() { return delegate.getUserInfo(); }
        @Override public OidcIdToken getIdToken() { return delegate.getIdToken(); }
        @Override public Map<String, Object> getAttributes() { return delegate.getAttributes(); }
        @Override public Collection<? extends GrantedAuthority> getAuthorities() { return delegate.getAuthorities(); }
        @Override public String getName() { return delegate.getName(); }
    }
}
