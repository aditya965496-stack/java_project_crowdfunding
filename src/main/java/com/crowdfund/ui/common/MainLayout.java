package com.crowdfund.ui.common;

import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.security.AuthenticatedUser;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Footer;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;

import java.util.Optional;

/**
 * Application shell with a responsive side navigation drawer.
 */
public class MainLayout extends AppLayout implements AfterNavigationObserver {

    private final AuthenticatedUser authenticatedUser;

    public MainLayout(AuthenticatedUser authenticatedUser) {
        this.authenticatedUser = authenticatedUser;

        setPrimarySection(Section.DRAWER);
        addDrawerContent();
        addHeaderContent();
    }

    private void addHeaderContent() {
        DrawerToggle toggle = new DrawerToggle();
        toggle.setAriaLabel("Menu toggle");

        Icon brandIcon = VaadinIcon.HANDSHAKE.create();
        brandIcon.setSize("18px");
        brandIcon.getStyle().set("color", UiComponents.COLOR_ACCENT);

        H1 appName = new H1("CrowdFund");
        appName.getStyle()
                .set("font-size", "17px")
                .set("font-weight", "600")
                .set("color", UiComponents.COLOR_TEXT_PRIMARY)
                .set("margin", "0")
                .set("line-height", "1");

        HorizontalLayout brand = new HorizontalLayout(brandIcon, appName);
        brand.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        brand.setSpacing(false);
        brand.getStyle().set("gap", "8px");

        HorizontalLayout header = new HorizontalLayout(toggle, brand);
        header.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        header.expand(brand);
        header.setWidthFull();
        header.setHeight("56px");
        header.getStyle()
                .set("padding", "0 24px")
                .set("background", UiComponents.COLOR_SURFACE)
                .set("border-bottom", "1px solid " + UiComponents.COLOR_HAIRLINE)
                .set("box-sizing", "border-box");

        authenticatedUser.get().ifPresent(user -> {
            Span userName = new Span(user.getName());
            userName.getStyle()
                    .set("font-size", "14px")
                    .set("font-weight", "500")
                    .set("color", UiComponents.COLOR_TEXT_PRIMARY);

            Span roleLabel = new Span(formatRole(user.getRole()));
            roleLabel.getStyle()
                    .set("font-size", "12px")
                    .set("color", UiComponents.COLOR_TEXT_MUTED)
                    .set("margin-right", "8px");

            Icon logoutIcon = VaadinIcon.SIGN_OUT.create();
            logoutIcon.setSize("16px");
            Button logoutBtn = new Button("Logout", logoutIcon,
                    e -> authenticatedUser.logout());
            logoutBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);

            header.add(userName, roleLabel, logoutBtn);
        });

        addToNavbar(true, header);
    }

    private void addDrawerContent() {
        Optional<User> maybeUser = authenticatedUser.get();
        if (maybeUser.isEmpty()) return;

        User user = maybeUser.get();
        SideNav nav = new SideNav();

        if (user.getRole() == Role.ADMIN) {
            nav.addItem(navItem("Dashboard", "admin", VaadinIcon.DASHBOARD));
            nav.addItem(navItem("Payment Verifications", "admin/payments", VaadinIcon.MONEY_DEPOSIT));
            nav.addItem(navItem("Users", "admin/users", VaadinIcon.USERS));
            nav.addItem(navItem("Campaigns", "admin/campaigns", VaadinIcon.CLIPBOARD_TEXT));
            nav.addItem(navItem("Settings", "admin/settings", VaadinIcon.COG));
            nav.addItem(navItem("Activity", "admin/activity", VaadinIcon.BELL));
        } else if (user.getRole() == Role.CREATOR) {
            nav.addItem(navItem("Dashboard", "creator", VaadinIcon.DASHBOARD));
            nav.addItem(navItem("My Campaigns", "creator/campaigns", VaadinIcon.CLIPBOARD_TEXT));
            nav.addItem(navItem("Create Campaign", "creator/campaigns/new", VaadinIcon.PLUS_CIRCLE));
            nav.addItem(navItem("Messages", "creator/messages", VaadinIcon.ENVELOPE));
        } else {
            nav.addItem(navItem("Dashboard", "contributor", VaadinIcon.DASHBOARD));
            nav.addItem(navItem("Browse Campaigns", "contributor/browse", VaadinIcon.SEARCH));
            nav.addItem(navItem("My Contributions", "contributor/history", VaadinIcon.WALLET));
            nav.addItem(navItem("Updates", "contributor/updates", VaadinIcon.BELL));
            nav.addItem(navItem("Profile", "contributor/profile", VaadinIcon.USER));
        }

        Scroller scroller = new Scroller(nav);
        scroller.setClassName("scroller");
        scroller.getStyle().set("padding", "16px");

        Span roleNote = new Span(formatRole(user.getRole()) + " workspace");
        roleNote.getStyle()
                .set("font-size", "12px")
                .set("color", UiComponents.COLOR_TEXT_MUTED);
        Footer footer = new Footer(roleNote);
        footer.getStyle()
                .set("padding", "16px")
                .set("border-top", "1px solid " + UiComponents.COLOR_HAIRLINE);

        addToDrawer(scroller, footer);
    }

    private SideNavItem navItem(String label, String path, VaadinIcon vaadinIcon) {
        Icon icon = vaadinIcon.create();
        icon.setSize("16px");
        icon.getStyle().set("color", UiComponents.COLOR_TEXT_SECONDARY);
        return new SideNavItem(label, path, icon);
    }

    private static String formatRole(Role role) {
        return switch (role) {
            case ADMIN -> "Admin";
            case CREATOR -> "Creator";
            case CONTRIBUTOR -> "Contributor";
        };
    }

    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        String path = event.getLocation().getPath();
        if (path.isEmpty() || path.equals("/")) {
            authenticatedUser.get().ifPresent(user -> {
                String target = switch (user.getRole()) {
                    case ADMIN -> "admin";
                    case CREATOR -> "creator";
                    case CONTRIBUTOR -> "contributor";
                };
                getUI().ifPresent(ui -> ui.navigate(target));
            });
        }
    }
}
