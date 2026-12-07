package com.crowdfund.ui.admin;

import com.crowdfund.entity.CampaignStatus;
import com.crowdfund.entity.Role;
import com.crowdfund.security.AuthenticatedUser;
import com.crowdfund.service.CampaignService;
import com.crowdfund.service.ContributionService;
import com.crowdfund.service.PasswordResetService;
import com.crowdfund.service.UserService;
import com.crowdfund.ui.common.MainLayout;
import com.crowdfund.ui.common.UiComponents;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

import java.math.BigDecimal;

/**
 * Admin dashboard showing key platform metrics and quick governance actions.
 */
@Route(value = "admin", layout = MainLayout.class)
@PageTitle("Admin Dashboard | CrowdFund")
@RolesAllowed("ADMIN")
public class AdminDashboardView extends VerticalLayout {

    public AdminDashboardView(UserService userService,
                              CampaignService campaignService,
                              ContributionService contributionService,
                              PasswordResetService passwordResetService,
                              AuthenticatedUser authenticatedUser) {
        UiComponents.configureDashboardLayout(this);

        VerticalLayout header = UiComponents.createPageHeader(
                "Platform Overview",
                "Monitor user counts, pending campaign approvals, and UPI payment verifications"
        );

        long totalUsers = userService.countAll();
        long totalCreators = userService.countByRole(Role.CREATOR);
        long totalContributors = userService.countByRole(Role.CONTRIBUTOR);
        long pendingCampaigns = campaignService.countByStatus(CampaignStatus.PENDING);
        long activeCampaigns = campaignService.countByStatus(CampaignStatus.ACTIVE);
        long totalContributions = contributionService.count();
        BigDecimal totalRaised = campaignService.totalRaised();
        long pendingPayments = contributionService.countPendingVerifications();
        long pendingResets = passwordResetService.countPendingRequests();

        HorizontalLayout statsRow1 = new HorizontalLayout(
                UiComponents.createStatCard("Total users", String.valueOf(totalUsers)),
                UiComponents.createStatCard("Creators", String.valueOf(totalCreators)),
                UiComponents.createStatCard("Contributors", String.valueOf(totalContributors)),
                UiComponents.createStatCard("Pending campaigns", String.valueOf(pendingCampaigns),
                        pendingCampaigns > 0 ? UiComponents.COLOR_WARNING : UiComponents.COLOR_TEXT_PRIMARY)
        );
        statsRow1.setWidthFull();
        statsRow1.setSpacing(false);
        statsRow1.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        HorizontalLayout statsRow2 = new HorizontalLayout(
                UiComponents.createStatCard("Pending payments", String.valueOf(pendingPayments),
                        pendingPayments > 0 ? UiComponents.COLOR_WARNING : UiComponents.COLOR_TEXT_PRIMARY),
                UiComponents.createStatCard("Active campaigns", String.valueOf(activeCampaigns)),
                UiComponents.createStatCard("Total contributions", String.valueOf(totalContributions)),
                UiComponents.createStatCard("Total raised", "₹" + totalRaised.toPlainString(), UiComponents.COLOR_ACCENT)
        );
        statsRow2.setWidthFull();
        statsRow2.setSpacing(false);
        statsRow2.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        H3 actionsHeading = new H3("Actions");
        actionsHeading.getStyle()
                .set("margin", "8px 0 0 0")
                .set("font-size", "16px")
                .set("font-weight", "500")
                .set("color", UiComponents.COLOR_TEXT_PRIMARY);

        Button verifyPaymentsBtn = new Button(
                "Verify payments (" + pendingPayments + ")",
                e -> getUI().ifPresent(ui -> ui.navigate("admin/payments"))
        );
        if (pendingPayments > 0) {
            verifyPaymentsBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        }

        Button reviewCampaignsBtn = new Button(
                "Review campaigns (" + pendingCampaigns + ")",
                e -> getUI().ifPresent(ui -> ui.navigate("admin/campaigns"))
        );

        Button resetRequestsBtn = new Button(
                "Password resets (" + pendingResets + ")",
                e -> getUI().ifPresent(ui -> ui.navigate("admin/users"))
        );

        Button activityBtn = new Button(
                "Activity monitor",
                e -> getUI().ifPresent(ui -> ui.navigate("admin/activity"))
        );
        activityBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        HorizontalLayout quickActions = new HorizontalLayout(verifyPaymentsBtn, reviewCampaignsBtn, resetRequestsBtn, activityBtn);
        quickActions.setSpacing(false);
        quickActions.getStyle().set("flex-wrap", "wrap").set("gap", "12px");

        add(header, statsRow1, statsRow2, actionsHeading, quickActions);
    }
}
