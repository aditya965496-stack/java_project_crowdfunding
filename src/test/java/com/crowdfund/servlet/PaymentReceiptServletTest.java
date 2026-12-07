package com.crowdfund.servlet;

import com.crowdfund.entity.*;
import com.crowdfund.service.ContributionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentReceiptServletTest {

    @Mock
    private ContributionService contributionService;

    private PaymentReceiptServlet servlet;
    private Contribution sampleContribution;

    @BeforeEach
    void setUp() {
        servlet = new PaymentReceiptServlet(contributionService);

        User creator = new User("Creator", "creator@test.com", "hash", Role.CREATOR);
        creator.setId(1L);

        User contributor = new User("<script>alert('xss')</script>Backer", "backer@test.com", "hash", Role.CONTRIBUTOR);
        contributor.setId(2L);

        Campaign campaign = new Campaign();
        campaign.setId(10L);
        campaign.setTitle("<b>Save Trees</b>");
        campaign.setCreator(creator);

        sampleContribution = new Contribution();
        sampleContribution.setId(42L);
        sampleContribution.setCampaign(campaign);
        sampleContribution.setContributor(contributor);
        sampleContribution.setAmount(new BigDecimal("500.00"));
        sampleContribution.setPaymentMethod("UPI");
        sampleContribution.setUpiId("merchant@oksbi");
        sampleContribution.setUtrNumber("UTR42");
        sampleContribution.setAdminNotes("<img src=x onerror=alert(1)>");
        sampleContribution.setStatus(ContributionStatus.SUCCESS);
        sampleContribution.setContributedAt(LocalDateTime.now());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("should return 401 Unauthorized when request is unauthenticated")
    void shouldRejectUnauthenticatedRequest() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/servlet/receipt");
        req.setParameter("id", "42");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.doGet(req, resp);

        assertEquals(401, resp.getStatus());
    }

    @Test
    @DisplayName("should return 403 Forbidden when another contributor requests someone else's receipt")
    void shouldRejectUnauthorizedUser() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("other@test.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_CONTRIBUTOR")))
        );
        when(contributionService.findById(42L)).thenReturn(Optional.of(sampleContribution));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/servlet/receipt");
        req.setParameter("id", "42");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.doGet(req, resp);

        assertEquals(403, resp.getStatus());
    }

    @Test
    @DisplayName("should render escaped HTML receipt for owning contributor")
    void shouldRenderHtmlEscapedReceiptForOwner() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("backer@test.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_CONTRIBUTOR")))
        );
        when(contributionService.findByUtrNumber("UTR42")).thenReturn(Optional.of(sampleContribution));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/servlet/receipt");
        req.setParameter("utr", "UTR42");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.doGet(req, resp);

        assertEquals(200, resp.getStatus());
        String html = resp.getContentAsString();
        assertFalse(html.contains("<script>"));
        assertFalse(html.contains("<img src=x"));
        assertTrue(html.contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;Backer"));
        assertTrue(html.contains("&lt;b&gt;Save Trees&lt;/b&gt;"));
        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"));
    }

    @Test
    @DisplayName("should allow ADMIN to view any receipt")
    void shouldAllowAdminAccess() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@crowdfund.com", "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );
        when(contributionService.findById(42L)).thenReturn(Optional.of(sampleContribution));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/servlet/receipt");
        req.setParameter("id", "42");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        servlet.doGet(req, resp);

        assertEquals(200, resp.getStatus());
        assertTrue(resp.getContentAsString().contains("₹500.00"));
    }
}
