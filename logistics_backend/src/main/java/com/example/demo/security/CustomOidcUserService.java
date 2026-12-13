package com.example.demo.security;

import com.example.demo.entity.User;
import com.example.demo.entity.User.Role;
import com.example.demo.repository.UserRepository;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Custom OIDC user service for Google OAuth2 account verification and linking.
 */
@Service
public class CustomOidcUserService extends OidcUserService {

    private final UserRepository userRepository;

    public CustomOidcUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcUser oidcUser = super.loadUser(userRequest);

        String rawEmail = oidcUser.getEmail();
        String googleId = oidcUser.getSubject();
        String givenName = oidcUser.getGivenName();
        String familyName = oidcUser.getFamilyName();
        String fullName = (givenName != null || familyName != null)
                ? ((givenName != null ? givenName : "") + " " + (familyName != null ? familyName : "")).trim()
                : oidcUser.getAttribute("name");
        String picture = oidcUser.getAttribute("picture");
        Boolean emailVerified = oidcUser.getEmailVerified();

        if (!Boolean.TRUE.equals(emailVerified)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("OAUTH_EMAIL_UNVERIFIED",
                            "Google email address is not verified. Please verify your email with Google first.",
                            null));
        }

        if (rawEmail == null || rawEmail.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("OAUTH_EMAIL_MISSING",
                            "Google account does not provide an email address.",
                            null));
        }

        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
        return createOrLinkOAuthAccount(oidcUser, googleId, normalizedEmail, fullName, picture);
    }

    @Transactional
    protected OidcUser createOrLinkOAuthAccount(OidcUser oidcUser,
                                                String googleId,
                                                String normalizedEmail,
                                                String fullName,
                                                String picture) {
        Optional<User> existingByGoogleId = userRepository.findByGoogleId(googleId);
        if (existingByGoogleId.isPresent()) {
            User user = existingByGoogleId.get();
            assertAccountActive(user);
            boolean changed = false;
            if (!user.isEmailVerified()) {
                user.setEmailVerified(true);
                changed = true;
            }
            if (fullName != null && !fullName.isBlank() && (user.getFullName() == null || user.getFullName().isBlank())) {
                user.setFullName(fullName);
                changed = true;
            }
            if (picture != null && !picture.isBlank() && (user.getPicture() == null || user.getPicture().isBlank())) {
                user.setPicture(picture);
                changed = true;
            }
            if (changed) {
                userRepository.save(user);
            }
            return buildOidcUser(user, oidcUser);
        }

        Optional<User> existingByEmail = userRepository.findByEmailIgnoreCaseForUpdate(normalizedEmail);
        if (existingByEmail.isPresent()) {
            User user = existingByEmail.get();
            assertAccountActive(user);
            user.setGoogleId(googleId);
            user.setEmailVerified(true);
            if (fullName != null && !fullName.isBlank() && (user.getFullName() == null || user.getFullName().isBlank())) {
                user.setFullName(fullName);
            }
            if (picture != null && !picture.isBlank() && (user.getPicture() == null || user.getPicture().isBlank())) {
                user.setPicture(picture);
            }
            userRepository.save(user);
            return buildOidcUser(user, oidcUser);
        }

        User newUser = new User();
        newUser.setEmail(normalizedEmail);
        newUser.setPassword(null);
        newUser.setRole(Role.CUSTOMER);
        newUser.setOrganizationId(TenantContext.DEFAULT_ORGANIZATION_ID);
        newUser.setGoogleId(googleId);
        newUser.setEmailVerified(true);
        if (fullName != null && !fullName.isBlank()) {
            newUser.setFullName(fullName);
        }
        if (picture != null && !picture.isBlank()) {
            newUser.setPicture(picture);
        }
        userRepository.saveAndFlush(newUser);
        return buildOidcUser(newUser, oidcUser);
    }

    private void assertAccountActive(User user) {
        if (!user.isEnabled()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("ACCOUNT_DISABLED",
                            "User account is disabled. Contact an administrator.",
                            null));
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(java.time.Instant.now())) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("ACCOUNT_LOCKED",
                            "User account is temporarily locked. Try again later.",
                            null));
        }
        if (user.getRole() != Role.CUSTOMER) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("OAUTH_PRIVILEGED_ROLE_FORBIDDEN",
                            "Privileged accounts must sign in via portal credentials and MFA.",
                            null));
        }
    }

    private OidcUser buildOidcUser(User user, OidcUser oidcUser) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
        authorities.addAll(oidcUser.getAuthorities());

        return new DefaultOidcUser(
                authorities,
                oidcUser.getIdToken(),
                oidcUser.getUserInfo(),
                "sub"
        );
    }
}
