package com.crowdfund.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitingFilterTest {

    private RateLimitingFilter filter;

    @BeforeEach
    void setUp() {
        RateLimiterService service = new RateLimiterService();
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "defaultRequestsPerMinute", 60);
        filter = new RateLimitingFilter(service);
        ReflectionTestUtils.setField(filter, "trustForwardedHeader", false);
    }

    @Test
    @DisplayName("should enforce 429 on repeated login POSTs even with matrix params or spoofed X-Forwarded-For")
    void shouldEnforceLoginRateLimitWithNormalizedPath() throws Exception {
        for (int i = 0; i < 15; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/login;jsessionid=ABC" + i);
            req.setRemoteAddr("10.0.0.5");
            req.addHeader("X-Forwarded-For", "198.51.100." + i);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            filter.doFilter(req, resp, new MockFilterChain());
            assertEquals(200, resp.getStatus());
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/login;jsessionid=BYPASS");
        blockedReq.setRemoteAddr("10.0.0.5");
        blockedReq.addHeader("X-Forwarded-For", "203.0.113.99");
        MockHttpServletResponse blockedResp = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedResp, new MockFilterChain());

        assertEquals(429, blockedResp.getStatus());
        assertNotNull(blockedResp.getHeader("Retry-After"));
    }
}
