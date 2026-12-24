package org.trackdev.api.configuration;

import io.jsonwebtoken.Jwts;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.trackdev.api.service.UserService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Filter that refreshes JWT tokens on each authenticated request.
 * This implements a "sliding session" mechanism where active users
 * have their token expiration extended automatically.
 * 
 * The refreshed token is returned in:
 * - X-Refreshed-Token header (for API clients)
 * - Updated trackdev_JWT cookie (for web clients)
 */
@Component
public class JWTTokenRefreshFilter extends OncePerRequestFilter {

    private static final String COOKIE_NAME = "trackdev_JWT";
    private static final String REFRESHED_TOKEN_HEADER = "X-Refreshed-Token";
    
    private final AuthorizationConfiguration authorizationConfiguration;
    private final CookieManager cookieManager;
    private final UserService userService;

    public JWTTokenRefreshFilter(
            AuthorizationConfiguration authorizationConfiguration,
            CookieManager cookieManager,
            UserService userService) {
        this.authorizationConfiguration = authorizationConfiguration;
        this.cookieManager = cookieManager;
        this.userService = userService;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // Set refreshed token BEFORE the filter chain processes the request.
        // This ensures the response header is set before the response body is written,
        // avoiding issues where response.setHeader() is silently ignored if the
        // response has already been committed (flushed to the client).
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

            if (authentication != null && authentication.isAuthenticated()
                    && authentication.getPrincipal() instanceof String) {

                // Skip token refresh for certain endpoints
                String requestPath = request.getServletPath();
                if (!shouldSkipRefresh(requestPath)) {
                    refreshToken(request, response, (String) authentication.getPrincipal());
                }
            }
        } catch (Exception e) {
            // Don't fail the request if token refresh fails
            // Just log and continue - the original token is still valid
            logger.debug("Token refresh failed: " + e.getMessage());
        }

        filterChain.doFilter(request, response);
    }
    
    /**
     * Send the client a new session token, replacing the one it holds. Does nothing for requests
     * authenticated with a personal access token, which must not be turned into a session.
     */
    public void refreshToken(HttpServletRequest request, HttpServletResponse response, String userId) {
        if (Boolean.TRUE.equals(request.getAttribute(PATAuthorizationFilter.PAT_AUTH_ATTRIBUTE))) {
            return;
        }

        String refreshedToken = generateRefreshedToken(userId);

        // Add refreshed token to response header
        response.setHeader(REFRESHED_TOKEN_HEADER, refreshedToken);

        // Also update the cookie for web clients
        String cookieTokenValue = Base64.getEncoder()
                .withoutPadding()
                .encodeToString(refreshedToken.getBytes());
        cookieManager.addSessionCookie(request, response, COOKIE_NAME, cookieTokenValue);
    }

    /**
     * Skip token refresh for certain endpoints to avoid unnecessary overhead.
     */
    private boolean shouldSkipRefresh(String requestPath) {
        return requestPath.startsWith("/auth/logout")
            || requestPath.startsWith("/auth/login")
            || requestPath.startsWith("/auth/recovery")
            || requestPath.startsWith("/swagger")
            || requestPath.startsWith("/v3/api-docs")
            || requestPath.matches("/sprints/\\d+/events");
    }
    
    /**
     * Generate a new JWT token with refreshed expiration time.
     */
    private String generateRefreshedToken(String userId) {
        // Taken before reading the user, so a revocation made meanwhile also covers this token
        long now = System.currentTimeMillis();

        // Fetch user data within transactional context to avoid lazy initialization issues
        List<String> userRoles = userService.getRoles(userId).stream()
                .map(roleName -> "ROLE_" + roleName)
                .collect(Collectors.toList());

        long durationInMilliseconds = authorizationConfiguration.getTokenLifetimeInMinutes() * 60L * 1000L;

        String token = Jwts
                .builder()
                .id(java.util.UUID.randomUUID().toString())  // Unique JTI for each token
                .subject(userId)  // User UUID as subject
                .claim("authorities", userRoles)
                .claim(JWTAuthorizationFilter.ISSUED_AT_MILLIS_CLAIM, now)
                .issuedAt(new Date(now))
                .expiration(new Date(now + durationInMilliseconds))
                .signWith(authorizationConfiguration.getKey())
                .compact();

        return "Bearer " + token;
    }
}
