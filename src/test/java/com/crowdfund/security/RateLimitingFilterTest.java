package com.crowdfund.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RateLimitingFilterTest {

    private RateLimiterService rateLimiterService;
    private RateLimitingFilter filter;

    @BeforeEach
    void setUp() {
        rateLimiterService = new RateLimiterService();
        ReflectionTestUtils.setField(rateLimiterService, "enabled", true);
        ReflectionTestUtils.setField(rateLimiterService, "defaultRequestsPerMinute", 60);

        filter = new RateLimitingFilter(rateLimiterService);
        ReflectionTestUtils.setField(filter, "trustProxyHeaders", false);
    }

    @Test
    @DisplayName("should enforce rate limits on POST /login and block brute-force attempts")
    void shouldRateLimitLoginEndpoint() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/login");
            req.setRemoteAddr("10.0.0.5");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            filter.doFilter(req, resp, chain);
            assertNotEquals(429, resp.getStatus());
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/login");
        blockedReq.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse blockedResp = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedResp, chain);

        assertEquals(429, blockedResp.getStatus());
        assertNotNull(blockedResp.getHeader("Retry-After"));
        verify(chain, times(5)).doFilter(any(), any());
    }

    @Test
    @DisplayName("should ignore spoofed X-Forwarded-For headers when trustProxyHeaders is false")
    void shouldIgnoreSpoofedXForwardedFor() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/login");
            req.setRemoteAddr("203.0.113.9");
            req.addHeader("X-Forwarded-For", "198.51.100." + i);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            filter.doFilter(req, resp, chain);
            assertNotEquals(429, resp.getStatus());
        }

        // Attacker rotates X-Forwarded-For again, but should still be blocked on real remoteAddr
        MockHttpServletRequest bypassAttempt = new MockHttpServletRequest("POST", "/login");
        bypassAttempt.setRemoteAddr("203.0.113.9");
        bypassAttempt.addHeader("X-Forwarded-For", "198.51.100.99");
        MockHttpServletResponse blockedResp = new MockHttpServletResponse();
        filter.doFilter(bypassAttempt, blockedResp, chain);

        assertEquals(429, blockedResp.getStatus());
    }
}
