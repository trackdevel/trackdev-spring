package org.trackdev.api.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.SecurityException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;
import org.trackdev.api.model.ErrorEntity;
import org.trackdev.api.repository.UserRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

public class JWTAuthorizationFilter extends OncePerRequestFilter {

    public static final String HEADER = "Authorization";
    public static final String PREFIX = "Bearer ";

    /**
     * Issue time in milliseconds. The standard "iat" claim only has seconds, too coarse to tell
     * whether a token was issued before or after a revocation.
     */
    public static final String ISSUED_AT_MILLIS_CLAIM = "iat_ms";

    private final AuthorizationConfiguration authorizationConfiguration;
    private final CookieManager cookieManager;
    private final UserRepository userRepository;

    public JWTAuthorizationFilter(AuthorizationConfiguration authorizationConfiguration, CookieManager cookieManager,
                                  UserRepository userRepository) {
        this.authorizationConfiguration = authorizationConfiguration;
        this.cookieManager = cookieManager;
        this.userRepository = userRepository;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        // Skip JWT validation if already authenticated by PAT filter
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().isAuthenticated()) {
            chain.doFilter(request, response);
            return;
        }

        try {
            Claims claims = validateToken(request);
            if (claims != null && isRevoked(claims)) {
                // Go on as anonymous: protected endpoints answer 401 and public ones still work
                SecurityContextHolder.clearContext();
                cookieManager.removeCookie(request, response, "trackdev_JWT");
                claims = null;
            }
            if (claims != null) {
                if (claims.get("authorities") != null) {
                    setUpSpringAuthentication(claims);
                } else {
                    SecurityContextHolder.clearContext();
                }
            }
            chain.doFilter(request, response);
        } catch (ExpiredJwtException | UnsupportedJwtException | MalformedJwtException | SecurityException e) {
            // For public endpoints, ignore JWT errors and proceed without authentication
            if (isPublicEndpoint(request)) {
                SecurityContextHolder.clearContext();
                cookieManager.removeCookie(request, response, "trackdev_JWT");
                chain.doFilter(request, response);
                return;
            }
            
            cookieManager.removeCookie(request, response, "trackdev_JWT");

            SimpleDateFormat dateFormat = new SimpleDateFormat(DateFormattingConfiguration.SIMPLE_DATE_FORMAT);
            ErrorEntity errorEntityResponse = new ErrorEntity(dateFormat.format(new Date()), HttpStatus.FORBIDDEN.value(), "Security error", e.getMessage());

            response.setStatus(HttpStatus.FORBIDDEN.value());
            PrintWriter out = response.getWriter();
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            out.print(new ObjectMapper().writeValueAsString(errorEntityResponse));
            out.flush();
        }
    }

    /**
     * Whether the token must be refused although it is valid: its user no longer exists or is
     * disabled, or it was issued before the user's tokens were last revoked (logout, disabled
     * account or password change).
     */
    private boolean isRevoked(Claims claims) {
        Number issuedAtMillis = claims.get(ISSUED_AT_MILLIS_CLAIM, Number.class);
        Date issuedAt = issuedAtMillis != null ? new Date(issuedAtMillis.longValue()) : claims.getIssuedAt();
        return userRepository.findSessionStatusById(claims.getSubject())
                .map(status -> !status.getEnabled() || isTokenStale(issuedAt, status.getTokensValidFrom()))
                .orElse(true);
    }

    static boolean isTokenStale(Date issuedAt, ZonedDateTime tokensValidFrom) {
        if (tokensValidFrom == null) {
            return false;
        }
        return issuedAt == null || issuedAt.toInstant().isBefore(tokensValidFrom.toInstant());
    }

    /**
     * Check if the request is for a public endpoint that doesn't require authentication.
     */
    private boolean isPublicEndpoint(HttpServletRequest request) {
        String path = request.getServletPath();
        
        // Auth endpoints
        if (path.equals("/auth/login") || path.startsWith("/auth/recovery")
                || path.equals("/auth/forgot-password")
                || path.startsWith("/auth/reset-password")) {
            return true;
        }
        
        // Invite endpoints
        if (path.startsWith("/invites")) {
            return true;
        }
        
        // Webhook endpoints
        if (path.startsWith("/hooks")) {
            return true;
        }
        
        return false;
    }

    private Claims validateToken(HttpServletRequest request) {
        String authenticationHeader = request.getHeader(HEADER);
        if (authenticationHeader != null) {
            if (authenticationHeader.startsWith(PREFIX)) {
                String token = authenticationHeader.replace(PREFIX, "");
                return Jwts.parser()
                           .verifyWith(authorizationConfiguration.getKey())
                           .build()
                           .parseSignedClaims(token)
                           .getPayload();
            } else {
                return null;
            }
        } else {
            Cookie tokenCookie = WebUtils.getCookie(request, "trackdev_JWT");
            if (tokenCookie != null) {
                String cv = tokenCookie.getValue();
                String decoded = new String(Base64.getDecoder().decode(cv));
                String token = decoded.replace(PREFIX, "");
                return Jwts.parser()
                           .verifyWith(authorizationConfiguration.getKey())
                           .build()
                           .parseSignedClaims(token)
                           .getPayload();
            } else {
                return null;
            }
        }
    }

    /**
     * Metodo para autenticarnos dentro del flujo de Spring
     *
     * @param claims
     */
    @SuppressWarnings("unchecked")
    private void setUpSpringAuthentication(Claims claims) {
        List<String> authorities = (List<String>) claims.get("authorities");

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(claims.getSubject(), null,
                authorities.stream().map(SimpleGrantedAuthority::new).collect(Collectors.toList()));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}