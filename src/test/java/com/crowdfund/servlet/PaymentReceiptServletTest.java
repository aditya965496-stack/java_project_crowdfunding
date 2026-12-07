package com.crowdfund.servlet;

import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.ContributionStatus;
import com.crowdfund.entity.User;
import com.crowdfund.service.ContributionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentReceiptServletTest {

    @Mock
    private ContributionService contributionService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @InjectMocks
    private PaymentReceiptServlet servlet;

    @Test
    @DisplayName("should reject unauthenticated requests with 401")
    void shouldRejectUnauthenticatedRequest() throws Exception {
        when(request.getUserPrincipal()).thenReturn(null);

        servlet.doGet(request, response);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
    }

    @Test
    @DisplayName("should block unrelated user from viewing another user's receipt (IDOR protection)")
    void shouldBlockHorizontalIdor() throws Exception {
        User contributor = new User();
        contributor.setName("Alice");
        contributor.setEmail("alice@example.com");

        User creator = new User();
        creator.setName("Creator");
        creator.setEmail("creator@example.com");

        Campaign campaign = new Campaign();
        campaign.setTitle("Clean Water Project");
        campaign.setCreator(creator);

        Contribution c = new Contribution();
        c.setId(42L);
        c.setContributor(contributor);
        c.setCampaign(campaign);
        c.setAmount(new BigDecimal("1000.00"));
        c.setStatus(ContributionStatus.SUCCESS);

        Principal otherUser = () -> "attacker@example.com";
        when(request.getUserPrincipal()).thenReturn(otherUser);
        when(request.isUserInRole("ADMIN")).thenReturn(false);
        when(request.getParameter("id")).thenReturn("42");
        when(contributionService.findById(42L)).thenReturn(Optional.of(c));

        StringWriter sw = new StringWriter();
        when(response.getWriter()).thenReturn(new PrintWriter(sw));

        servlet.doGet(request, response);

        verify(response).setStatus(HttpServletResponse.SC_FORBIDDEN);
        assertTrue(sw.toString().contains("Access Denied"));
    }

    @Test
    @DisplayName("should fetch receipt via ContributionService for owner and escape HTML output")
    void shouldDelegateToServiceAndEscapeHtml() throws Exception {
        User contributor = new User();
        contributor.setName("<script>alert(1)</script>Alice");
        contributor.setEmail("alice@example.com");

        Campaign campaign = new Campaign();
        campaign.setTitle("Clean Water <b>Project</b>");

        Contribution c = new Contribution();
        c.setId(42L);
        c.setContributor(contributor);
        c.setCampaign(campaign);
        c.setAmount(new BigDecimal("1000.00"));
        c.setPaymentMethod("UPI");
        c.setUpiId("adityalive49@oksbi");
        c.setUtrNumber("UTR-42");
        c.setStatus(ContributionStatus.SUCCESS);
        c.setContributedAt(LocalDateTime.now());

        Principal owner = () -> "alice@example.com";
        when(request.getUserPrincipal()).thenReturn(owner);
        when(request.isUserInRole("ADMIN")).thenReturn(false);
        when(request.getParameter("id")).thenReturn(null);
        when(request.getParameter("utr")).thenReturn("UTR-42");
        when(contributionService.findByUtrNumber("UTR-42")).thenReturn(Optional.of(c));

        StringWriter sw = new StringWriter();
        when(response.getWriter()).thenReturn(new PrintWriter(sw));

        servlet.doGet(request, response);

        verify(response).setStatus(HttpServletResponse.SC_OK);
        String html = sw.toString();
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;Alice"));
        assertTrue(html.contains("Clean Water &lt;b&gt;Project&lt;/b&gt;"));
    }
}
