package com.example.demo.security;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleOAuthAccountLinkingTest {

    @Mock
    private UserRepository userRepository;

    @Test
    void existingPrivilegedAccountIsBlockedFromSilentOAuthLinking() {
        User existing = new User("Admin.User@Virex.com", "$2a$10$hash", User.Role.ADMIN);
        existing.setId(42L);
        existing.setOrganizationId("DEFAULT");

        when(userRepository.findByGoogleId("sub-123")).thenReturn(java.util.Optional.empty());
        when(userRepository.findByEmailIgnoreCaseForUpdate("admin.user@virex.com"))
                .thenReturn(java.util.Optional.of(existing));

        CustomOidcUserService service = new CustomOidcUserService(userRepository);
        OidcUser googleUser = buildOidcUser("sub-123", "Admin.User@Virex.com", true);

        assertThatThrownBy(() -> service.createOrLinkOAuthAccount(
                googleUser, "sub-123", "admin.user@virex.com", "Admin User", "https://pic.test/a.png"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .satisfies(ex -> assertThat(((OAuth2AuthenticationException) ex).getError().getErrorCode())
                        .isEqualTo("OAUTH_PRIVILEGED_ROLE_FORBIDDEN"))
                .hasMessageContaining("Privileged accounts");
    }

    @Test
    void lockedAccountIsRejectedDuringOAuthLinking() {
        User locked = new User("locked.cust@virex.com", null, User.Role.CUSTOMER);
        locked.setId(44L);
        locked.setOrganizationId("DEFAULT");
        locked.setLockedUntil(Instant.now().plusSeconds(600));

        when(userRepository.findByGoogleId("sub-locked")).thenReturn(java.util.Optional.of(locked));

        CustomOidcUserService service = new CustomOidcUserService(userRepository);
        OidcUser googleUser = buildOidcUser("sub-locked", "locked.cust@virex.com", true);

        assertThatThrownBy(() -> service.createOrLinkOAuthAccount(
                googleUser, "sub-locked", "locked.cust@virex.com", "Locked User", null))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .satisfies(ex -> assertThat(((OAuth2AuthenticationException) ex).getError().getErrorCode())
                        .isEqualTo("ACCOUNT_LOCKED"));
    }

    @Test
    void existingCustomerAccountLinksGoogleIdAndPreservesRole() {
        User existing = new User("Cust.User@Virex.com", "$2a$10$hash", User.Role.CUSTOMER);
        existing.setId(43L);
        existing.setOrganizationId("DEFAULT");

        when(userRepository.findByGoogleId("sub-456")).thenReturn(java.util.Optional.empty());
        when(userRepository.findByEmailIgnoreCaseForUpdate("cust.user@virex.com"))
                .thenReturn(java.util.Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomOidcUserService service = new CustomOidcUserService(userRepository);
        OidcUser googleUser = buildOidcUser("sub-456", "Cust.User@Virex.com", true);

        OidcUser linked = service.createOrLinkOAuthAccount(
                googleUser, "sub-456", "cust.user@virex.com", "Cust User", "https://pic.test/a.png");

        assertThat(existing.getId()).isEqualTo(43L);
        assertThat(existing.getRole()).isEqualTo(User.Role.CUSTOMER);
        assertThat(existing.getGoogleId()).isEqualTo("sub-456");
        assertThat(existing.isEmailVerified()).isTrue();
        assertThat(linked.getAuthorities())
                .extracting(Object::toString)
                .contains("ROLE_CUSTOMER");
    }

    @Test
    void brandNewGoogleUserGetsDefaultNonPrivilegedCustomerRole() {
        when(userRepository.findByGoogleId("sub-999")).thenReturn(java.util.Optional.empty());
        when(userRepository.findByEmailIgnoreCaseForUpdate("new.user@virex.com"))
                .thenReturn(java.util.Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomOidcUserService service = new CustomOidcUserService(userRepository);
        OidcUser googleUser = buildOidcUser("sub-999", "new.user@virex.com", true);

        OidcUser created = service.createOrLinkOAuthAccount(
                googleUser, "sub-999", "new.user@virex.com", "New User", null);

        assertThat(created.getAuthorities())
                .extracting(Object::toString)
                .contains("ROLE_CUSTOMER")
                .doesNotContain("ROLE_ADMIN", "ROLE_OPERATOR");
    }

    @Test
    void failureHandlerNormalizesUnverifiedEmailCodeAndRedirectsToFrontendLogin() throws Exception {
        OAuth2FailureHandler handler = new OAuth2FailureHandler("http://localhost:5173/");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(
                request,
                response,
                new OAuth2AuthenticationException(new OAuth2Error("OAUTH_EMAIL_UNVERIFIED", "Email not verified", null))
        );

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FOUND);
        assertThat(response.getRedirectedUrl())
                .startsWith("http://localhost:5173/login?error=oauth_unverified_email");
    }

    @Test
    void successHandlerIssuesOneTimeOpaqueCodeWithoutJwtOrPiiInRedirectUrl() throws Exception {
        User user = new User("cust@virex.com", null, User.Role.CUSTOMER);
        user.setId(7L);
        user.setTokenVersion(3);
        user.setOrganizationId("DEFAULT");

        when(userRepository.findByGoogleId("sub-7")).thenReturn(java.util.Optional.of(user));
        OAuth2OneTimeCodeService codeService = new OAuth2OneTimeCodeService();
        OAuth2SuccessHandler handler = new OAuth2SuccessHandler(
                userRepository, codeService, "http://localhost:5173");

        OidcUser principal = buildOidcUser("sub-7", "cust@virex.com", true);
        Authentication auth = mock(Authentication.class);
        when(auth.getPrincipal()).thenReturn(principal);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(request, response, auth);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FOUND);
        String redirect = response.getRedirectedUrl();
        assertThat(redirect)
                .startsWith("http://localhost:5173/oauth/callback?")
                .contains("code=")
                .contains("provider=google")
                .doesNotContain("token=")
                .doesNotContain("email=")
                .doesNotContain("role=");

        verify(userRepository).findByGoogleId("sub-7");
    }

    private static OidcUser buildOidcUser(String sub, String email, boolean verified) {
        Instant now = Instant.now();
        Map<String, Object> claims = Map.of(
                "sub", sub,
                "email", email,
                "email_verified", verified,
                "name", "Test User"
        );
        OidcIdToken idToken = new OidcIdToken("id-token-val", now, now.plusSeconds(300), claims);
        OidcUserInfo userInfo = new OidcUserInfo(claims);
        return new DefaultOidcUser(
                List.of(new SimpleGrantedAuthority("OIDC_USER")),
                idToken,
                userInfo,
                "sub"
        );
    }
}
