package com.crowdfund.ui.creator;

import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.CampaignStatus;
import com.crowdfund.entity.User;
import com.crowdfund.security.AuthenticatedUser;
import com.crowdfund.service.CampaignService;
import com.crowdfund.service.ContributionService;
import com.crowdfund.ui.common.MainLayout;
import com.crowdfund.ui.common.UiComponents;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Creator's dashboard with campaign analytics and summary statistics.
 */
@Route(value = "creator", layout = MainLayout.class)
@PageTitle("Creator Dashboard | CrowdFund")
@RolesAllowed("CREATOR")
public class CreatorDashboardView extends VerticalLayout {

    public CreatorDashboardView(CampaignService campaignService,
                                ContributionService contributionService,
                                AuthenticatedUser authenticatedUser) {
        UiComponents.configureDashboardLayout(this);

        User creator = authenticatedUser.get().orElseThrow();
        VerticalLayout titleBlock = UiComponents.createPageHeader(
                "Creator Overview",
                "Fundraising progress and contributor activity for " + creator.getName()
        );

        Button newCampaignBtn = new Button("Create campaign",
                e -> getUI().ifPresent(ui -> ui.navigate("creator/campaigns/new")));
        newCampaignBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout headerRow = new HorizontalLayout(titleBlock, newCampaignBtn);
        headerRow.setWidthFull();
        headerRow.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        headerRow.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        headerRow.setSpacing(false);
        headerRow.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        List<Campaign> campaigns = campaignService.findByCreator(creator);

        BigDecimal totalRaised = campaigns.stream()
                .map(c -> c.getRaisedAmount() != null ? c.getRaisedAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, (a, b) -> a.add(b));
        BigDecimal totalGoal = campaigns.stream()
                .map(c -> c.getGoalAmount() != null ? c.getGoalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, (a, b) -> a.add(b));
        int overallProgress = totalGoal.compareTo(BigDecimal.ZERO) > 0
                ? totalRaised.multiply(BigDecimal.valueOf(100))
                    .divide(totalGoal, 0, RoundingMode.HALF_UP).intValue()
                : 0;
        long activeCampaigns = campaigns.stream()
                .filter(c -> c.getStatus() == CampaignStatus.ACTIVE).count();
        long pendingCampaigns = campaigns.stream()
                .filter(c -> c.getStatus() == CampaignStatus.PENDING).count();
        long totalContributors = campaigns.stream()
                .mapToLong(campaignService::countDistinctContributors).sum();

        HorizontalLayout stats = new HorizontalLayout(
                UiComponents.createStatCard("Total campaigns", String.valueOf(campaigns.size())),
                UiComponents.createStatCard("Active", String.valueOf(activeCampaigns)),
                UiComponents.createStatCard("Pending approval", String.valueOf(pendingCampaigns),
                        pendingCampaigns > 0 ? UiComponents.COLOR_WARNING : UiComponents.COLOR_TEXT_PRIMARY),
                UiComponents.createStatCard("Total raised", "₹" + totalRaised.toPlainString(), UiComponents.COLOR_ACCENT)
        );
        stats.setWidthFull();
        stats.setSpacing(false);
        stats.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        HorizontalLayout stats2 = new HorizontalLayout(
                UiComponents.createStatCard("Combined goal", "₹" + totalGoal.toPlainString()),
                UiComponents.createStatCard("Overall progress", overallProgress + "%"),
                UiComponents.createStatCard("Distinct contributors", String.valueOf(totalContributors))
        );
        stats2.setWidthFull();
        stats2.setSpacing(false);
        stats2.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        H3 campaignHeader = new H3("Your campaigns");
        campaignHeader.getStyle()
                .set("margin", "8px 0 0 0")
                .set("font-size", "16px")
                .set("font-weight", "500")
                .set("color", UiComponents.COLOR_TEXT_PRIMARY);

        VerticalLayout campaignList = new VerticalLayout();
        campaignList.setPadding(false);
        campaignList.setSpacing(false);
        campaignList.getStyle().set("gap", "12px");

        if (campaigns.isEmpty()) {
            campaignList.add(UiComponents.createEmptyState(
                    "You have not created any campaigns yet. Submit a campaign to start raising funds.",
                    "Create first campaign",
                    () -> getUI().ifPresent(ui -> ui.navigate("creator/campaigns/new"))
            ));
        } else {
            for (Campaign c : campaigns) {
                campaignList.add(createCampaignProgressCard(c, campaignService));
            }
        }

        add(headerRow, stats, stats2, campaignHeader, campaignList);
    }

    private Div createCampaignProgressCard(Campaign c, CampaignService campaignService) {
        Div card = new Div();
        card.getStyle()
                .set("background", UiComponents.COLOR_SURFACE)
                .set("border", "1px solid " + UiComponents.COLOR_HAIRLINE)
                .set("border-radius", "12px")
                .set("padding", "20px 24px")
                .set("box-shadow", "0 1px 2px rgba(0, 0, 0, 0.04)")
                .set("width", "100%")
                .set("box-sizing", "border-box");

        H3 title = new H3(c.getTitle());
        title.getStyle()
                .set("margin", "0")
                .set("font-size", "16px")
                .set("font-weight", "500")
                .set("color", UiComponents.COLOR_TEXT_PRIMARY);

        Span statusBadge = new Span(c.getStatus().name());
        statusBadge.getElement().getThemeList().add("badge small");
        switch (c.getStatus()) {
            case ACTIVE -> statusBadge.getElement().getThemeList().add("success");
            case PENDING -> statusBadge.getElement().getThemeList().add("contrast");
            case COMPLETED -> statusBadge.getElement().getThemeList().add("primary");
            case REJECTED, EXPIRED -> statusBadge.getElement().getThemeList().add("error");
            default -> {}
        }

        HorizontalLayout cardTop = new HorizontalLayout(title, statusBadge);
        cardTop.setWidthFull();
        cardTop.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        cardTop.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        cardTop.setPadding(false);

        int progress = c.getProgressPercentage();
        Div progressBar = UiComponents.createProgressBar(progress, "8px");
        progressBar.getStyle().set("margin", "12px 0");

        Span info = new Span("₹" + c.getRaisedAmount().toPlainString()
                + " of ₹" + c.getGoalAmount().toPlainString()
                + " (" + progress + "%) • "
                + campaignService.countDistinctContributors(c) + " contributors"
                + " • Deadline " + c.getDeadline());
        info.getStyle()
                .set("font-size", "13px")
                .set("color", UiComponents.COLOR_TEXT_SECONDARY)
                .set("font-variant-numeric", "tabular-nums");

        card.add(cardTop, progressBar, info);
        return card;
    }
}
