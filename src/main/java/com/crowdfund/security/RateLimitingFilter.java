package com.crowdfund.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Filter that applies HTTP 429 rate limiting to REST and webhook endpoints under /api/**.
 */
@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private final RateLimiterService rateLimiterService;

    @org.springframework.beans.factory.annotation.Value("${crowdfund.ratelimit.trust-forwarded-header:false}")
    private boolean trustForwardedHeader;

    public RateLimitingFilter(RateLimiterService rateLimiterService) {
        this.rateLimiterService = rateLimiterService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = resolvePath(request);
        boolean isLoginPost = "/login".equals(path) && "POST".equalsIgnoreCase(request.getMethod());
        return !path.startsWith("/api/") && !isLoginPost;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String clientIp = getClientIp(request);
        String path = resolvePath(request);
        boolean isLoginPost = "/login".equals(path) && "POST".equalsIgnoreCase(request.getMethod());
        String limitKey = (isLoginPost ? "login:" : "api:" + path + ":") + clientIp;

        // Login POST allows 15/min, webhook endpoints 60/min, other APIs 100/min
        int capacity = isLoginPost ? 15 : (path.startsWith("/api/webhooks") ? 60 : 100);
        RateLimiterService.RateLimitResult result = rateLimiterService.checkRateLimit(
                limitKey, capacity, Duration.ofMinutes(1));

        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.getRemainingTokens()));

        if (!result.isAllowed()) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("Retry-After", String.valueOf(result.getRetryAfterSeconds()));
            response.getWriter().write(String.format(
                    "{\"status\":429,\"error\":\"Too Many Requests\",\"message\":\"Rate limit exceeded. Retry after %d seconds.\"}",
                    result.getRetryAfterSeconds()));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolvePath(HttpServletRequest request) {
        String raw = request.getRequestURI();
        if (raw == null) {
            return "";
        }
        int semicolon = raw.indexOf(';');
        if (semicolon >= 0) {
            raw = raw.substring(0, semicolon);
        }
        return raw.replaceAll("/{2,}", "/");
    }

    private String getClientIp(HttpServletRequest request) {
        if (trustForwardedHeader) {
            String xf = request.getHeader("X-Forwarded-For");
            if (xf != null && !xf.isBlank()) {
                return xf.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
