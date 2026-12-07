package com.crowdfund.servlet;

import com.crowdfund.entity.Contribution;
import com.crowdfund.service.ContributionService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Standard Jakarta HttpServlet demonstrating Java Web Servlets & Web Integration.
 * Delegates data lookup to {@link ContributionService} for proper MVC separation.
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
        java.security.Principal principal = req.getUserPrincipal();
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            resp.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Authentication required to view payment receipts.");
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
        resp.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");

        try (PrintWriter out = resp.getWriter()) {
            if (contributionOpt.isEmpty()) {
                resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
                out.println("<!DOCTYPE html><html><head><title>Receipt Not Found</title></head>");
                out.println("<body style='font-family:sans-serif;text-align:center;padding:50px;'>");
                out.println("<h2 style='color:#e53935;'>Receipt Not Found</h2>");
                out.println("<p>No contribution record found matching your query parameters.</p>");
                out.println("<a href='/'>Back to CrowdFund</a></body></html>");
                return;
            }

            Contribution c = contributionOpt.get();
            if (!isAuthorizedToView(req, principal.getName(), c)) {
                resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
                out.println("<!DOCTYPE html><html><head><title>Access Denied</title></head>");
                out.println("<body style='font-family:sans-serif;text-align:center;padding:50px;'>");
                out.println("<h2 style='color:#e53935;'>Access Denied</h2>");
                out.println("<p>You do not have permission to view this payment receipt.</p>");
                out.println("<a href='/'>Back to CrowdFund</a></body></html>");
                return;
            }

            resp.setStatus(HttpServletResponse.SC_OK);

            String formattedDate = c.getContributedAt() != null
                    ? c.getContributedAt().format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
                    : "N/A";

            String receiptRef = c.getUtrNumber() != null ? c.getUtrNumber() : String.valueOf(c.getId());

            out.println("<!DOCTYPE html>");
            out.println("<html lang='en'>");
            out.println("<head>");
            out.println("<meta charset='UTF-8'>");
            out.println("<title>CrowdFund Payment Receipt - " + escapeHtml(receiptRef) + "</title>");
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
            out.println("<p style='margin:4px 0 0 0;color:#666;'>Official Payment &amp; Contribution Receipt</p>");

            String badgeClass = "badge-pending";
            String badgeText = "Pending Admin Verification";
            if ("SUCCESS".equals(c.getStatus().name())) {
                badgeClass = "badge-success";
                badgeText = "Verified &amp; Approved";
            } else if ("REJECTED".equals(c.getStatus().name())) {
                badgeClass = "badge-rejected";
                badgeText = "Payment Rejected";
            }
            out.println("<span class='badge " + badgeClass + "'>" + badgeText + "</span>");
            out.println("</div>");

            String contributorDisplay = c.getContributor() != null
                    ? escapeHtml(c.getContributor().getName()) + " (" + escapeHtml(c.getContributor().getEmail()) + ")"
                    : "N/A";
            String campaignTitle = c.getCampaign() != null ? escapeHtml(c.getCampaign().getTitle()) : "N/A";

            out.println("<div class='row'><span class='label'>Contribution ID</span><span class='value'>#" + c.getId() + "</span></div>");
            out.println("<div class='row'><span class='label'>Transaction Date</span><span class='value'>" + escapeHtml(formattedDate) + "</span></div>");
            out.println("<div class='row'><span class='label'>Contributor</span><span class='value'>" + contributorDisplay + "</span></div>");
            out.println("<div class='row'><span class='label'>Campaign</span><span class='value'>" + campaignTitle + "</span></div>");
            out.println("<div class='row'><span class='label'>Payment Method</span><span class='value'>" + escapeHtml(c.getPaymentMethod()) + "</span></div>");
            out.println("<div class='row'><span class='label'>Target UPI ID</span><span class='value'>" + escapeHtml(c.getUpiId()) + "</span></div>");
            out.println("<div class='row'><span class='label'>UTR / Ref Number</span><span class='value'>" + escapeHtml(c.getUtrNumber() != null ? c.getUtrNumber() : "N/A") + "</span></div>");

            if (c.getAdminNotes() != null && !c.getAdminNotes().isBlank()) {
                out.println("<div class='row'><span class='label'>Admin Note</span><span class='value'>" + escapeHtml(c.getAdminNotes()) + "</span></div>");
            }

            out.println("<div class='amount-box'>");
            out.println("<div class='amount-title'>Total Contribution Amount</div>");
            out.println("<div class='amount-val'>&#8377;" + escapeHtml(c.getAmount().toPlainString()) + "</div>");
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

    private static boolean isAuthorizedToView(HttpServletRequest req, String callerEmail, Contribution c) {
        if (req.isUserInRole("ADMIN")) {
            return true;
        }
        if (c.getContributor() != null && c.getContributor().getEmail() != null
                && c.getContributor().getEmail().equalsIgnoreCase(callerEmail)) {
            return true;
        }
        return c.getCampaign() != null
                && c.getCampaign().getCreator() != null
                && c.getCampaign().getCreator().getEmail() != null
                && c.getCampaign().getCreator().getEmail().equalsIgnoreCase(callerEmail);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
