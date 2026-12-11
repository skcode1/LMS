package com.example.demo.security;

import com.example.demo.entity.User;
import com.example.demo.entity.User.Role;
import com.example.demo.repository.UserRepository;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserServiceDelegate;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserServiceDelegate.OidcUserRequestDelegate;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority;
import org.springframework.security.oauth2.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.oidc.user.OidcUser;
import org.springframework.security.oauth2.oidc.user.OidcUserAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Custom OIDC user service for Google OAuth2 account linking.
 *
 * Behavior:
 * 1. Rejects accounts where Google's email_verified claim is not explicitly true.
 * 2. Looks up existing user by google_id (sub claim). If found, returns that user,
 *    preserving their role, MFA state, session_version, and all historical records.
 * 3. If no google_id match, locks and looks up by normalized email.
 * 4. If an existing manual account matches by email, links google_id onto that
 *    existing entity, sets email_verified=true, backfills name/avatar if empty,
 *    and preserves id/role/password/mfa/sessionVersion/audit history.
 * 5. If no user exists, creates a new verified User with ROLE_OPERATOR.
 * 6. All operations run inside @Transactional with SELECT ... FOR UPDATE to prevent
 *    race-condition account splitting.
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

        // Extract claims
        String email = oidcUser.getEmail();
        String googleId = oidcUser.getSubject();
        String givenName = oidcUser.getGivenName();
        String familyName = oidcUser.getFamilyName();
        String fullName = (givenName != null || familyName != null)
                ? ((givenName != null ? givenName : "") + " " + (familyName != null ? familyName : "")).trim()
                : oidcUser.getAttribute("name");
        String picture = oidcUser.getAttribute("picture");
        Boolean emailVerified = oidcUser.getEmailVerified();

        // Reject unverified Google emails immediately
        if (!Boolean.TRUE.equals(emailVerified)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("oauth_email_unverified",
                            "Google email address is not verified. Please verify your email with Google first.",
                            null));
        }

        if (email == null || email.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("oauth_email_missing",
                            "Google account does not provide an email address.",
                            null));
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        return createOrLinkOAuthAccount(oidcUser, googleId, normalizedEmail, fullName, picture);
    }

    @Transactional
    private OidcUser createOrLinkOAuthAccount(OidcUser oidcUser,
                                              String googleId,
                                              String normalizedEmail,
                                              String fullName,
                                              String picture) {
        // 1. Look up by google_id
        Optional<User> existingByGoogleId = userRepository.findByGoogleId(googleId);
        if (existingByGoogleId.isPresent()) {
            User user = existingByGoogleId.get();
            // Backfill profile fields if empty, preserve everything else
            boolean changed = false;
            if (user.getEmailVerified() == false) {
                user.setEmailVerified(true);
                changed = true;
            }
            if (fullName != null && fullName.isBlank() == false && (user.getFullName() == null || user.getFullName().isBlank())) {
                user.setFullName(fullName);
                changed = true;
            }
            if (picture != null && picture.isBlank() == false && (user.getPicture() == null || user.getPicture().isBlank())) {
                user.setPicture(picture);
                changed = true;
            }
            if (changed) {
                userRepository.save(user);
            }
            return buildOidcUser(user, oidcUser);
        }

        // 2. Lock and look up by email (SELECT ... FOR UPDATE via repository)
        Optional<User> existingByEmail = userRepository.findByEmailIgnoreCaseForUpdate(normalizedEmail);
        if (existingByEmail.isPresent()) {
            User user = existingByEmail.get();
            // Link Google ID to existing manual account
            user.setGoogleId(googleId);
            user.setEmailVerified(true);
            if (fullName != null && fullName.isBlank() == false && (user.getFullName() == null || user.getFullName().isBlank())) {
                user.setFullName(fullName);
            }
            if (picture != null && picture.isBlank() == false && (user.getPicture() == null || user.getPicture().isBlank())) {
                user.setPicture(picture);
            }
            userRepository.save(user);
            return buildOidcUser(user, oidcUser);
        }

        // 3. Create new verified user with ROLE_OPERATOR
        User newUser = new User();
        newUser.setEmail(normalizedEmail);
        newUser.setPassword(null); // OAuth-only account, no password
        newUser.setRole(Role.OPERATOR);
        userRepository.save(newUser);
        userRepository.flush();

        // Link google_id after insert (id now assigned)
        newUser.setGoogleId(googleId);
        newUser.setEmailVerified(true);
        if (fullName != null && fullName.isBlank() == false) {
            newUser.setFullName(fullName);
        }
        if (picture != null && picture.isBlank() == false) {
            newUser.setPicture(picture);
        }
        userRepository.save(newUser);
        return buildOidcUser(newUser, oidcUser);
    }

    private OidcUser buildOidcUser(User user, OidcUser oidcUser) {
        // Build authorities from user role plus OAuth2UserAuthority
        Set<GrantedAuthority> authorities = new HashSet<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
        // Copy existing authorities from OIDC user
        for (GrantedAuthority auth : oidcUser.getAuthorities()) {
            authorities.add(auth);
        }

        return new DefaultOidcUser(
                authorities,
                oidcUser.getIdToken(),
                oidcUser.getUserInfo(),
                "sub",
                "email",
                "name"
        );
    }
}
