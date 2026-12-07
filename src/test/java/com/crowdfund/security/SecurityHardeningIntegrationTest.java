package com.crowdfund.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityHardeningIntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Test
    @DisplayName("should emit CSP, X-Content-Type-Options, X-Frame-Options, and HttpOnly cookie headers")
    void shouldEmitSecurityHeaders() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/login"))
                .GET()
                .build();

        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, resp.statusCode());
        assertEquals("nosniff", resp.headers().firstValue("X-Content-Type-Options").orElse(null));
        assertEquals("SAMEORIGIN", resp.headers().firstValue("X-Frame-Options").orElse(null));

        String csp = resp.headers().firstValue("Content-Security-Policy").orElse("");
        assertTrue(csp.contains("default-src 'self'"), "Expected default-src 'self' in CSP: " + csp);
        assertTrue(csp.contains("object-src 'none'"), "Expected object-src 'none' in CSP: " + csp);

        List<String> cookies = resp.headers().allValues("Set-Cookie");
        if (!cookies.isEmpty()) {
            assertTrue(cookies.stream().anyMatch(c -> c.contains("HttpOnly")));
        }
    }

    @Test
    @DisplayName("should block unauthenticated access to payment proofs, receipts, and protected portals")
    void shouldDenyUnauthenticatedProtectedEndpoints() throws Exception {
        for (String path : List.of(
                "/uploads/payments/sample_upi_receipt.png",
                "/api/servlet/receipt?id=1",
                "/admin",
                "/h2-console"
        )) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("http://localhost:" + port + path))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            assertTrue(resp.statusCode() == 302 || resp.statusCode() == 401 || resp.statusCode() == 403,
                    "Expected redirect or 401/403 for unauthenticated path " + path + ", got " + resp.statusCode());
        }
    }

    @Test
    @DisplayName("should reject webhook callbacks without valid X-Webhook-Signature")
    void shouldRejectUnsignedWebhook() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/webhooks/payment"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"eventType\":\"payment.succeeded\",\"data\":{\"campaignId\":1}}"))
                .build();

        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, resp.statusCode());
    }

    @Test
    @DisplayName("should harden production profile without fallback credential literals")
    void shouldValidateProductionProfileHardening() throws Exception {
        Properties prod = new Properties();
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("application-prod.properties")) {
            assertNotNull(is, "application-prod.properties must exist");
            prod.load(is);
        }

        assertEquals("true", prod.getProperty("server.servlet.session.cookie.http-only"));
        assertEquals("true", prod.getProperty("server.servlet.session.cookie.secure"));
        assertEquals("strict", prod.getProperty("server.servlet.session.cookie.same-site"));
        assertEquals("validate", prod.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("false", prod.getProperty("spring.h2.console.enabled"));
        assertEquals("false", prod.getProperty("crowdfund.seed.demo-data"));
        assertEquals("false", prod.getProperty("crowdfund.ratelimit.trust-proxy-headers"));

        // Ensure production secrets have zero hardcoded fallback values
        assertEquals("${DB_PASSWORD}", prod.getProperty("spring.datasource.password"));
        assertEquals("${ADMIN_PASSWORD}", prod.getProperty("crowdfund.security.admin.password"));
        assertEquals("${PAYMENT_WEBHOOK_SECRET}", prod.getProperty("crowdfund.payment.webhook.secret"));
        assertEquals("${PAYMENT_API_KEY}", prod.getProperty("crowdfund.payment.api-key"));
    }
}
