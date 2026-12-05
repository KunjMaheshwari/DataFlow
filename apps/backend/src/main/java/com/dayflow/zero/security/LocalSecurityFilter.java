package com.dayflow.zero.security;

import com.dayflow.zero.common.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces zero-trust localhost security for all requests:
 * 1. Loopback-only remote address.
 * 2. Strict Host header validation (anti-DNS-rebinding).
 * 3. Platform-aware Tauri Origin validation + explicit CORS preflight (no wildcards).
 * 4. Rejects tokens in URL query parameters.
 * 5. Constant-time X-DayFlow-Token validation on all protected API endpoints.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class LocalSecurityFilter extends OncePerRequestFilter {

    public static final String TOKEN_HEADER = "X-DayFlow-Token";

    private static final Set<String> LOOPBACK_ADDRS = Set.of(
            "127.0.0.1",
            "::1",
            "0:0:0:0:0:0:0:1"
    );

    private static final Set<String> TAURI_ORIGINS = Set.of(
            "tauri://localhost",
            "http://tauri.localhost",
            "https://tauri.localhost"
    );

    private static final Set<String> DEV_ORIGINS = Set.of(
            "http://127.0.0.1:5173",
            "http://localhost:5173"
    );

    private static final Set<String> FORBIDDEN_QUERY_TOKEN_KEYS = Set.of(
            "token",
            "session_token",
            "sessiontoken",
            "access_token",
            "x-dayflow-token",
            "dayflow_token"
    );

    private final SessionTokenHolder tokenHolder;
    private final SecurityProperties securityProperties;
    private final ObjectMapper objectMapper;

    public LocalSecurityFilter(
            SessionTokenHolder tokenHolder,
            SecurityProperties securityProperties,
            ObjectMapper objectMapper) {
        this.tokenHolder = tokenHolder;
        this.securityProperties = securityProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        // 1. Loopback remote address check
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || !LOOPBACK_ADDRS.contains(remoteAddr)) {
            writeError(response, HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Non-loopback request rejected",
                    "DayFlow Zero only accepts loopback connections.");
            return;
        }

        // 2. Strict Host header validation (anti-DNS-rebinding)
        String hostHeader = request.getHeader(HttpHeaders.HOST);
        int localPort = request.getLocalPort();
        if (!isValidHost(hostHeader, localPort)) {
            writeError(response, HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Invalid Host header",
                    "Requests must target the bound loopback address.");
            return;
        }

        // 3. Platform-aware Origin validation & explicit CORS handling
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null) {
            if (!isAllowedOrigin(origin)) {
                writeError(response, HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "Disallowed Origin",
                        "Cross-origin requests from unauthorized websites are rejected.");
                return;
            }
            applyCorsHeaders(response, origin);
        }

        // Handle CORS preflight explicitly (no auth header on browser preflight)
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            if (origin == null) {
                writeError(response, HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "Invalid CORS preflight",
                        "Preflight requests require an allowed Origin header.");
                return;
            }
            response.setStatus(HttpStatus.NO_CONTENT.value());
            return;
        }

        // 4. Reject tokens passed via URL query parameters
        if (containsTokenInQuery(request.getQueryString())) {
            writeError(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Token in URL rejected",
                    "Session tokens must be sent in the X-DayFlow-Token header, never in URLs.");
            return;
        }

        // 5. Authenticate all /api/v1/** endpoints with constant-time comparison
        String providedToken = request.getHeader(TOKEN_HEADER);
        if (!tokenHolder.matches(providedToken)) {
            writeError(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Authentication required",
                    "Missing or invalid X-DayFlow-Token header.");
            return;
        }

        // Defensive security headers on every response
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");

        filterChain.doFilter(request, response);
    }

    private boolean isValidHost(String hostHeader, int localPort) {
        if (hostHeader == null || hostHeader.isBlank()) {
            return false;
        }
        String normalized = hostHeader.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("127.0.0.1:" + localPort) || normalized.equals("[::1]:" + localPort)) {
            return true;
        }
        return securityProperties.isAllowDevOrigins()
                && normalized.equals("localhost:" + localPort);
    }

    private boolean isAllowedOrigin(String origin) {
        String normalized = origin.trim().toLowerCase(Locale.ROOT);
        if (TAURI_ORIGINS.contains(normalized)) {
            return true;
        }
        return securityProperties.isAllowDevOrigins() && DEV_ORIGINS.contains(normalized);
    }

    private void applyCorsHeaders(HttpServletResponse response, String origin) {
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
        response.setHeader(HttpHeaders.VARY, HttpHeaders.ORIGIN);
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "GET, POST, PUT, PATCH, DELETE, OPTIONS");
        response.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, "Content-Type, Accept, X-Request-Id, " + TOKEN_HEADER);
        response.setHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "X-Request-Id");
        response.setHeader(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "600");
    }

    private boolean containsTokenInQuery(String queryString) {
        if (queryString == null || queryString.isBlank()) {
            return false;
        }
        String[] pairs = queryString.split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            String key = (eq >= 0 ? pair.substring(0, eq) : pair).trim().toLowerCase(Locale.ROOT);
            if (FORBIDDEN_QUERY_TOKEN_KEYS.contains(key)) {
                return true;
            }
        }
        return false;
    }

    private void writeError(
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String title,
            String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiError error = ApiError.of(code, title, status.value(), detail);
        objectMapper.writeValue(response.getWriter(), error);
    }
}
