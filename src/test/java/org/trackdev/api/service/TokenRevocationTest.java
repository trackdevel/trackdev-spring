package org.trackdev.api.service;

import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.trackdev.api.configuration.AuthorizationConfiguration;
import org.trackdev.api.configuration.CookieManager;
import org.trackdev.api.configuration.JWTAuthorizationFilter;
import org.trackdev.api.configuration.JWTTokenRefreshFilter;
import org.trackdev.api.configuration.PATAuthorizationFilter;
import org.trackdev.api.configuration.UserType;
import org.trackdev.api.entity.PasswordResetToken;
import org.trackdev.api.entity.PersonalAccessToken;
import org.trackdev.api.entity.Role;
import org.trackdev.api.entity.User;
import org.trackdev.api.repository.PasswordResetTokenRepository;
import org.trackdev.api.repository.PersonalAccessTokenRepository;
import org.trackdev.api.repository.UserPushTokenRepository;
import org.trackdev.api.repository.UserRepository;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Session tokens issued before the user's last revocation must stop working, and so must personal
 * access tokens when the password changes or the account is disabled.
 */
@ExtendWith(MockitoExtension.class)
class TokenRevocationTest {

    private static final String USER_ID = "user-1";
    /** Half-way through a second, where the "iat" claim alone cannot order the events. */
    private static final Instant REVOKED_AT =
            Instant.ofEpochSecond(Instant.now().getEpochSecond() - 60).plusMillis(500);

    @Mock private UserRepository userRepository;
    @Mock private CookieManager cookieManager;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private UserPushTokenRepository userPushTokenRepository;
    @Mock private PasswordResetTokenRepository passwordResetTokenRepository;
    @Mock private PersonalAccessTokenRepository personalAccessTokenRepository;

    private AuthorizationConfiguration authorizationConfiguration;
    private UserService userService;

    @BeforeEach
    void setUp() {
        authorizationConfiguration = new AuthorizationConfiguration();
        authorizationConfiguration.setTokenLifetimeInMinutes(60);
        authorizationConfiguration.setSecretKeyBase("test-only-key-".repeat(8));

        userService = new UserService();
        ReflectionTestUtils.setField(userService, "repo", userRepository);
        ReflectionTestUtils.setField(userService, "passwordEncoder", passwordEncoder);
        ReflectionTestUtils.setField(userService, "userPushTokenRepository", userPushTokenRepository);
        ReflectionTestUtils.setField(userService, "personalAccessTokenRepository", personalAccessTokenRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ---- filter

    @Test
    @DisplayName("nothing revoked: the token works")
    void noRevocation_isAccepted() throws Exception {
        assertEquals(USER_ID, authenticatedUser(token(REVOKED_AT.minusSeconds(30), true), null));
    }

    @Test
    @DisplayName("a token issued before the revocation, even by 1 ms, is anonymous and loses its cookie")
    void issuedBefore_isRejected() throws Exception {
        assertNull(authenticatedUser(token(REVOKED_AT.minusSeconds(30), true), REVOKED_AT));
        assertNull(authenticatedUser(token(REVOKED_AT.minusMillis(1), true), REVOKED_AT));
        verify(cookieManager, times(2)).removeCookie(any(), any(), eq("trackdev_JWT"));
    }

    @Test
    @DisplayName("a token issued after the revocation, even in the same second, works")
    void issuedAfter_isAccepted() throws Exception {
        assertEquals(USER_ID, authenticatedUser(token(REVOKED_AT, true), REVOKED_AT));
        assertEquals(USER_ID, authenticatedUser(token(REVOKED_AT.plusMillis(100), true), REVOKED_AT));
    }

    @Test
    @DisplayName("tokens from before this feature only have iat, which is rounded down")
    void withoutMillisClaim_fallsBackToIat() throws Exception {
        assertNull(authenticatedUser(token(REVOKED_AT.plusMillis(100), false), REVOKED_AT));
        assertEquals(USER_ID, authenticatedUser(token(REVOKED_AT.plusSeconds(1), false), REVOKED_AT));
    }

    @Test
    @DisplayName("a token without issue time is rejected once there is a revocation")
    void withoutIssueTime_isRejected() throws Exception {
        String token = Jwts.builder().subject(USER_ID).claim("authorities", List.of("ROLE_STUDENT"))
                .signWith(authorizationConfiguration.getKey()).compact();

        assertNull(authenticatedUser(token, REVOKED_AT));
        assertEquals(USER_ID, authenticatedUser(token, null));
    }

    @Test
    @DisplayName("a disabled account is anonymous even if its tokens were never revoked")
    void disabledUser_isRejected() throws Exception {
        String token = token(Instant.now(), true);

        assertNull(userSeenWith(token, Optional.of(new Status(false, null))));
        assertNull(userSeenWith(token, Optional.of(new Status(false, REVOKED_AT.atZone(ZoneId.of("UTC"))))));
        verify(cookieManager, times(2)).removeCookie(any(), any(), eq("trackdev_JWT"));
    }

    @Test
    @DisplayName("a user that no longer exists is anonymous")
    void deletedUser_isRejected() throws Exception {
        assertNull(userSeenWith(token(Instant.now(), true), Optional.empty()));
    }

    // ---- refresh

    @Test
    @DisplayName("a token refreshed right after a revocation works")
    void refreshedToken_survivesPreviousRevocation() throws Exception {
        User user = user();
        user.addRole(new Role(UserType.STUDENT));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        userService.revokeTokens(USER_ID);

        MockHttpServletResponse response = new MockHttpServletResponse();
        refreshFilter().refreshToken(new MockHttpServletRequest(), response, USER_ID);

        String refreshed = response.getHeader("X-Refreshed-Token");
        assertNotNull(refreshed);
        assertEquals(USER_ID, authenticatedUser(refreshed.replace("Bearer ", ""), revokedAt().toInstant()));
    }

    @Test
    @DisplayName("a personal access token request never gets a session token")
    void personalAccessToken_isNotTurnedIntoSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(PATAuthorizationFilter.PAT_AUTH_ATTRIBUTE, true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        refreshFilter().refreshToken(request, response, USER_ID);

        assertNull(response.getHeader("X-Refreshed-Token"));
        verifyNoInteractions(cookieManager);
    }

    // ---- what revokes

    @Test
    @DisplayName("revocation time has the precision of the column")
    void revokeTokens_storesMilliseconds() {
        userService.revokeTokens(USER_ID);

        assertEquals(0, revokedAt().getNano() % 1_000_000);
    }

    @Test
    void passwordChange_revokes() {
        User user = user();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(userRepository.findByEmail(user.getEmail())).thenReturn(user);
        when(passwordEncoder.matches("old", "hash")).thenReturn(true);

        userService.changePasswordWithVerification(USER_ID, "old", "new");

        assertAllAccessRevoked();
    }

    @Test
    void passwordChangeWithoutVerification_revokes() {
        userService.changePassword(user(), "new");

        assertAllAccessRevoked();
    }

    @Test
    @DisplayName("logout ends the sessions but leaves personal access tokens alone")
    void logout_keepsPersonalAccessTokens() {
        userService.revokeTokens(USER_ID);

        assertNotNull(revokedAt());
        verifyNoInteractions(personalAccessTokenRepository);
    }

    @Test
    void failedPasswordChange_doesNotRevoke() {
        User user = user();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(userRepository.findByEmail(user.getEmail())).thenReturn(user);

        assertThrows(RuntimeException.class, () -> userService.changePasswordWithVerification(USER_ID, "bad", "new"));

        verify(userRepository, never()).updateTokensValidFrom(any(), any());
        verifyNoInteractions(personalAccessTokenRepository);
    }

    @Test
    void recoveryCode_revokes() {
        User user = user();
        when(userRepository.findByEmail(user.getEmail())).thenReturn(user);
        when(passwordEncoder.matches(eq("code"), any())).thenReturn(true);

        userService.recoverPassword(user.getEmail(), "code", "new");

        assertAllAccessRevoked();
    }

    @Test
    void passwordReset_revokes() {
        PasswordResetToken resetToken = mock(PasswordResetToken.class);
        when(resetToken.isValid()).thenReturn(true);
        when(resetToken.getUser()).thenReturn(user());
        when(passwordResetTokenRepository.findByTokenAndUsedFalse("reset")).thenReturn(Optional.of(resetToken));
        PasswordResetService service = new PasswordResetService();
        ReflectionTestUtils.setField(service, "repo", passwordResetTokenRepository);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "passwordEncoder", passwordEncoder);

        service.resetPassword("reset", "new");

        assertAllAccessRevoked();
    }

    @Test
    void disablingUser_revokes_andEnablingDoesNot() {
        User admin = user();
        admin.addRole(new Role(UserType.ADMIN));

        setEnabled(admin, true);
        verify(userRepository, never()).updateTokensValidFrom(anyString(), any());
        verifyNoInteractions(personalAccessTokenRepository);

        setEnabled(admin, false);
        assertAllAccessRevoked();
    }

    @Test
    @DisplayName("using a personal access token writes only its last use, which cannot undo a revocation")
    void personalAccessTokenUse_doesNotSaveTheRow() {
        PersonalAccessToken pat = new PersonalAccessToken("ci", "hash", "tdpat_", user(), null);
        ReflectionTestUtils.setField(pat, "id", "pat-1");
        when(personalAccessTokenRepository.findByTokenHashAndRevokedFalse(any())).thenReturn(Optional.of(pat));
        PersonalAccessTokenService service = new PersonalAccessTokenService();
        ReflectionTestUtils.setField(service, "repo", personalAccessTokenRepository);

        assertSame(pat, service.authenticate("tdpat_made-up"));

        verify(personalAccessTokenRepository).updateLastUsedAt(eq("pat-1"), any());
        verify(personalAccessTokenRepository, never()).save(any());
        assertNull(pat.getLastUsedAt(), "a changed entity would be written back whole at commit");
    }

    // ---- helpers

    private record Status(Boolean getEnabled, ZonedDateTime getTokensValidFrom)
            implements UserRepository.SessionStatus {
    }

    private void assertAllAccessRevoked() {
        assertNotNull(revokedAt());
        verify(personalAccessTokenRepository).revokeAllByUserId(USER_ID);
    }

    private void setEnabled(User admin, boolean enabled) {
        userService.editMyUser(admin, user(), null, null, null, null, null, null, null, null, Optional.of(enabled), null);
    }

    private ZonedDateTime revokedAt() {
        ArgumentCaptor<ZonedDateTime> at = ArgumentCaptor.forClass(ZonedDateTime.class);
        verify(userRepository).updateTokensValidFrom(eq(USER_ID), at.capture());
        return at.getValue();
    }

    private JWTTokenRefreshFilter refreshFilter() {
        return new JWTTokenRefreshFilter(authorizationConfiguration, cookieManager, userService);
    }

    private String token(Instant issuedAt, boolean withMillis) {
        var builder = Jwts.builder().subject(USER_ID).claim("authorities", List.of("ROLE_STUDENT"))
                .issuedAt(Date.from(issuedAt)).expiration(Date.from(Instant.now().plusSeconds(600)));
        if (withMillis) {
            builder.claim(JWTAuthorizationFilter.ISSUED_AT_MILLIS_CLAIM, issuedAt.toEpochMilli());
        }
        return builder.signWith(authorizationConfiguration.getKey()).compact();
    }

    private String authenticatedUser(String token, Instant tokensValidFrom) throws Exception {
        return userSeenWith(token, Optional.of(new Status(true,
                tokensValidFrom == null ? null : tokensValidFrom.atZone(ZoneId.of("UTC")))));
    }

    /** Runs the real filter and returns the user the rest of the chain sees, null if anonymous. */
    private String userSeenWith(String token, Optional<UserRepository.SessionStatus> status) throws Exception {
        SecurityContextHolder.clearContext();
        when(userRepository.findSessionStatusById(USER_ID)).thenReturn(status);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/users");
        request.setServletPath("/users");
        request.addHeader("Authorization", "Bearer " + token);

        AtomicReference<Authentication> seen = new AtomicReference<>();
        boolean[] chainCalled = {false};
        new JWTAuthorizationFilter(authorizationConfiguration, cookieManager, userRepository)
                .doFilter(request, new MockHttpServletResponse(), (req, res) -> {
                    chainCalled[0] = true;
                    seen.set(SecurityContextHolder.getContext().getAuthentication());
                });
        assertTrue(chainCalled[0], "the chain must go on, or a revoked token would get an empty 200");
        return seen.get() == null ? null : (String) seen.get().getPrincipal();
    }

    private static User user() {
        User user = new User("user", "Full Name", "user@test.invalid", "hash");
        user.setEnabled(true);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }
}
