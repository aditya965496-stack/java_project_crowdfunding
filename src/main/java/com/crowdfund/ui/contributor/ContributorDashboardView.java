package com.crowdfund.ui.contributor;

import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.Contribution;
import com.crowdfund.entity.User;
import com.crowdfund.security.AuthenticatedUser;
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
import java.util.List;

/**
 * Contributor dashboard with contribution summary and supported campaigns.
 */
@Route(value = "contributor", layout = MainLayout.class)
@PageTitle("Contributor Dashboard | CrowdFund")
@RolesAllowed("CONTRIBUTOR")
public class ContributorDashboardView extends VerticalLayout {

    public ContributorDashboardView(ContributionService contributionService,
                                    AuthenticatedUser authenticatedUser) {
        UiComponents.configureDashboardLayout(this);

        User contributor = authenticatedUser.get().orElseThrow();
        VerticalLayout titleBlock = UiComponents.createPageHeader(
                "Contributor Overview",
                "Verified pledges and supported campaigns for " + contributor.getName()
        );

        Button browseBtn = new Button("Browse campaigns",
                e -> getUI().ifPresent(ui -> ui.navigate("contributor/browse")));
        browseBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout headerRow = new HorizontalLayout(titleBlock, browseBtn);
        headerRow.setWidthFull();
        headerRow.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        headerRow.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        headerRow.setSpacing(false);
        headerRow.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        BigDecimal totalContributed = contributionService.totalByContributor(contributor);
        List<Contribution> contributions = contributionService.findByContributor(contributor);
        List<Campaign> supported = contributionService.campaignsSupportedBy(contributor);

        HorizontalLayout stats = new HorizontalLayout(
                UiComponents.createStatCard("Total contributed", "₹" + totalContributed.toPlainString(), UiComponents.COLOR_ACCENT),
                UiComponents.createStatCard("Contributions", String.valueOf(contributions.size())),
                UiComponents.createStatCard("Campaigns supported", String.valueOf(supported.size()))
        );
        stats.setWidthFull();
        stats.setSpacing(false);
        stats.getStyle().set("flex-wrap", "wrap").set("gap", "16px");

        H3 campaignsHeader = new H3("Supported campaigns");
        campaignsHeader.getStyle()
                .set("margin", "8px 0 0 0")
                .set("font-size", "16px")
                .set("font-weight", "500")
                .set("color", UiComponents.COLOR_TEXT_PRIMARY);

        VerticalLayout campaignList = new VerticalLayout();
        campaignList.setPadding(false);
        campaignList.setSpacing(false);
        campaignList.getStyle().set("gap", "12px");

        if (supported.isEmpty()) {
            campaignList.add(UiComponents.createEmptyState(
                    "You have not supported any campaigns yet. Browse active campaigns to make a contribution.",
                    "Browse campaigns",
                    () -> getUI().ifPresent(ui -> ui.navigate("contributor/browse"))
            ));
        } else {
            for (Campaign c : supported) {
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
                        + " (" + progress + "% funded)");
                info.getStyle()
                        .set("font-size", "13px")
                        .set("color", UiComponents.COLOR_TEXT_SECONDARY)
                        .set("font-variant-numeric", "tabular-nums");

                card.add(cardTop, progressBar, info);
                campaignList.add(card);
            }
        }

        add(headerRow, stats, campaignsHeader, campaignList);
    }
}
