package com.crowdfund.servlet;

import com.crowdfund.entity.Contribution;
import com.crowdfund.service.ContributionService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Standard Jakarta HttpServlet demonstrating Java Web Servlets & Web Integration.
 * Delegates persistence lookups to {@link ContributionService} (MVC separation),
 * enforces owner/admin authorization, and HTML-escapes all rendered fields to prevent XSS.
 * Endpoint: /api/servlet/receipt?id=... or ?utr=...
 */
@Component
public class PaymentReceiptServlet extends HttpServlet {

    private final ContributionService contributionService;

    public PaymentReceiptServlet(ContributionService contributionService) {
        this.contributionService = contributionService;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            resp.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
            return;
        }

        String idParam = req.getParameter("id");
        String utrParam = req.getParameter("utr");

        Optional<Contribution> contributionOpt = Optional.empty();

        if (idParam != null && !idParam.isBlank()) {
            try {
                contributionOpt = contributionService.findById(Long.parseLong(idParam.trim()));
            } catch (NumberFormatException ignored) {
            }
        } else if (utrParam != null && !utrParam.isBlank()) {
            contributionOpt = contributionService.findByUtrNumber(utrParam.trim());
        }

        resp.setContentType("text/html;charset=UTF-8");
        resp.setCharacterEncoding("UTF-8");

        if (contributionOpt.isEmpty()) {
            resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
            try (PrintWriter out = resp.getWriter()) {
                out.println("<!DOCTYPE html><html><head><title>Receipt Not Found</title></head>");
                out.println("<body style='font-family:sans-serif;text-align:center;padding:50px;'>");
                out.println("<h2 style='color:#e53935;'>Receipt Not Found</h2>");
                out.println("<p>No contribution record found matching your query parameters.</p>");
                out.println("<a href='/'>Back to CrowdFund</a></body></html>");
            }
            return;
        }

        Contribution c = contributionOpt.get();
        if (!isAuthorizedToView(auth, c)) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "You do not have permission to view this receipt.");
            return;
        }

        resp.setStatus(HttpServletResponse.SC_OK);

        String formattedDate = c.getContributedAt() != null
                ? c.getContributedAt().format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
                : "N/A";

        String safeTitleRef = HtmlUtils.htmlEscape(c.getUtrNumber() != null ? c.getUtrNumber() : String.valueOf(c.getId()));
        String contributorName = c.getContributor() != null && c.getContributor().getName() != null
                ? c.getContributor().getName() : "N/A";
        String contributorEmail = c.getContributor() != null && c.getContributor().getEmail() != null
                ? c.getContributor().getEmail() : "N/A";
        String campaignTitle = c.getCampaign() != null && c.getCampaign().getTitle() != null
                ? c.getCampaign().getTitle() : "N/A";

        String safeContributor = HtmlUtils.htmlEscape(contributorName + " (" + contributorEmail + ")");
        String safeCampaign = HtmlUtils.htmlEscape(campaignTitle);
        String safeMethod = HtmlUtils.htmlEscape(c.getPaymentMethod() != null ? c.getPaymentMethod() : "N/A");
        String safeUpiId = HtmlUtils.htmlEscape(c.getUpiId() != null ? c.getUpiId() : "N/A");
        String safeUtr = HtmlUtils.htmlEscape(c.getUtrNumber() != null ? c.getUtrNumber() : "N/A");
        String safeAmount = HtmlUtils.htmlEscape(c.getAmount() != null ? c.getAmount().toPlainString() : "0.00");

        try (PrintWriter out = resp.getWriter()) {
            out.println("<!DOCTYPE html>");
            out.println("<html lang='en'>");
            out.println("<head>");
            out.println("<meta charset='UTF-8'>");
            out.println("<title>CrowdFund Payment Receipt - " + safeTitleRef + "</title>");
            out.println("<style>");
            out.println("body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #f4f6f8; margin: 0; padding: 40px 20px; }");
            out.println(".receipt { max-width: 600px; margin: auto; background: #fff; padding: 32px; border-radius: 12px; box-shadow: 0 4px 16px rgba(0,0,0,0.08); }");
            out.println(".header { border-bottom: 2px solid #e0e0e0; padding-bottom: 20px; margin-bottom: 24px; text-align: center; }");
            out.println(".logo { font-size: 26px; font-weight: 700; color: #1976d2; }");
            out.println(".badge { display: inline-block; padding: 4px 12px; border-radius: 16px; font-size: 13px; font-weight: 600; margin-top: 8px; }");
            out.println(".badge-success { background: #e8f5e9; color: #2e7d32; }");
            out.println(".badge-pending { background: #fff8e1; color: #f57f17; }");
            out.println(".badge-rejected { background: #ffebee; color: #c62828; }");
            out.println(".row { display: flex; justify-content: space-between; padding: 10px 0; border-bottom: 1px dashed #eee; font-size: 15px; }");
            out.println(".label { color: #666; }");
            out.println(".value { font-weight: 600; color: #222; }");
            out.println(".amount-box { margin-top: 24px; background: #e3f2fd; padding: 18px; border-radius: 8px; text-align: center; }");
            out.println(".amount-title { font-size: 14px; color: #0277bd; }");
            out.println(".amount-val { font-size: 30px; font-weight: 700; color: #01579b; margin: 4px 0 0 0; }");
            out.println(".footer { margin-top: 30px; text-align: center; font-size: 12px; color: #888; }");
            out.println("@media print { body { background: #fff; padding: 0; } .receipt { box-shadow: none; border: 1px solid #ccc; } .no-print { display: none; } }");
            out.println("</style>");
            out.println("</head>");
            out.println("<body>");
            out.println("<div class='receipt'>");
            out.println("<div class='header'>");
            out.println("<div class='logo'>CrowdFund Platform</div>");
            out.println("<p style='margin:4px 0 0 0;color:#666;'>Official Payment & Contribution Receipt</p>");

            String badgeClass = "badge-pending";
            String badgeText = "Pending Admin Verification";
            if (c.getStatus() != null && "SUCCESS".equals(c.getStatus().name())) {
                badgeClass = "badge-success";
                badgeText = "Verified & Approved";
            } else if (c.getStatus() != null && "REJECTED".equals(c.getStatus().name())) {
                badgeClass = "badge-rejected";
                badgeText = "Payment Rejected";
            }
            out.println("<span class='badge " + badgeClass + "'>" + badgeText + "</span>");
            out.println("</div>");

            out.println("<div class='row'><span class='label'>Contribution ID</span><span class='value'>#" + c.getId() + "</span></div>");
            out.println("<div class='row'><span class='label'>Transaction Date</span><span class='value'>" + HtmlUtils.htmlEscape(formattedDate) + "</span></div>");
            out.println("<div class='row'><span class='label'>Contributor</span><span class='value'>" + safeContributor + "</span></div>");
            out.println("<div class='row'><span class='label'>Campaign</span><span class='value'>" + safeCampaign + "</span></div>");
            out.println("<div class='row'><span class='label'>Payment Method</span><span class='value'>" + safeMethod + "</span></div>");
            out.println("<div class='row'><span class='label'>Target UPI ID</span><span class='value'>" + safeUpiId + "</span></div>");
            out.println("<div class='row'><span class='label'>UTR / Ref Number</span><span class='value'>" + safeUtr + "</span></div>");

            if (c.getAdminNotes() != null && !c.getAdminNotes().isBlank()) {
                out.println("<div class='row'><span class='label'>Admin Note</span><span class='value'>"
                        + HtmlUtils.htmlEscape(c.getAdminNotes()) + "</span></div>");
            }

            out.println("<div class='amount-box'>");
            out.println("<div class='amount-title'>Total Contribution Amount</div>");
            out.println("<div class='amount-val'>₹" + safeAmount + "</div>");
            out.println("</div>");

            out.println("<div class='footer'>");
            out.println("<p>Generated by CrowdFund Payment Servlet (Jakarta Servlet API)</p>");
            out.println("<button class='no-print' onclick='window.print()' style='padding:8px 16px;background:#1976d2;color:#fff;border:none;border-radius:4px;cursor:pointer;font-weight:600;'>Print / Save as PDF</button>");
            out.println("</div>");
            out.println("</div>");
            out.println("</body>");
            out.println("</html>");
        }
    }

    private boolean isAuthorizedToView(Authentication auth, Contribution c) {
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            return true;
        }
        String currentUserEmail = auth.getName();
        if (currentUserEmail == null) {
            return false;
        }
        if (c.getContributor() != null && currentUserEmail.equalsIgnoreCase(c.getContributor().getEmail())) {
            return true;
        }
        return c.getCampaign() != null
                && c.getCampaign().getCreator() != null
                && currentUserEmail.equalsIgnoreCase(c.getCampaign().getCreator().getEmail());
    }
}
