package com.crowdfund.ui.common;

import com.crowdfund.service.PasswordResetService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.login.LoginForm;
import com.vaadin.flow.component.login.LoginI18n;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

/**
 * Login page backed by Spring Security form login, with an admin-approved
 * password reset flow restricted to non-admin users.
 */
@Route("login")
@PageTitle("Login | CrowdFund")
@AnonymousAllowed
public class LoginView extends VerticalLayout implements BeforeEnterObserver {

    private final LoginForm loginForm = new LoginForm();
    private final PasswordResetService passwordResetService;

    public LoginView(PasswordResetService passwordResetService) {
        this.passwordResetService = passwordResetService;

        setSizeFull();
        setAlignItems(Alignment.CENTER);
        setJustifyContentMode(JustifyContentMode.CENTER);
        getStyle().set("background", UiComponents.COLOR_BG_PAGE);

        loginForm.setAction("login");
        loginForm.setForgotPasswordButtonVisible(true);
        loginForm.addForgotPasswordListener(e -> openForgotPasswordDialog());

        LoginI18n i18n = LoginI18n.createDefault();
        i18n.getForm().setUsername("Email or Username");
        i18n.getForm().setTitle("Sign in");
        i18n.getForm().setForgotPassword("Forgot password?");
        loginForm.setI18n(i18n);

        Icon brandIcon = VaadinIcon.HANDSHAKE.create();
        brandIcon.setSize("20px");
        brandIcon.getStyle().set("color", UiComponents.COLOR_ACCENT);

        H1 title = new H1("CrowdFund");
        title.getStyle()
                .set("color", UiComponents.COLOR_TEXT_PRIMARY)
                .set("margin", "0")
                .set("font-size", "20px")
                .set("font-weight", "600");

        HorizontalLayout brandRow = new HorizontalLayout(brandIcon, title);
        brandRow.setDefaultVerticalComponentAlignment(Alignment.CENTER);
        brandRow.setSpacing(false);
        brandRow.getStyle().set("gap", "8px");

        Span subtitle = new Span("Sign in to manage campaigns or pledges");
        subtitle.getStyle()
                .set("color", UiComponents.COLOR_TEXT_SECONDARY)
                .set("font-size", "14px")
                .set("text-align", "center");

        Anchor registerLink = new Anchor("register", "Create an account");
        registerLink.getStyle()
                .set("margin-top", "8px")
                .set("font-size", "14px")
                .set("color", UiComponents.COLOR_ACCENT);

        VerticalLayout card = new VerticalLayout(brandRow, subtitle, loginForm, registerLink);
        card.setAlignItems(Alignment.CENTER);
        card.setSpacing(false);
        card.setMaxWidth("420px");
        card.setWidth("92vw");
        card.getStyle()
                .set("background", UiComponents.COLOR_SURFACE)
                .set("padding", "32px")
                .set("gap", "12px")
                .set("border-radius", "16px")
                .set("border", "1px solid " + UiComponents.COLOR_HAIRLINE)
                .set("box-shadow", "0 8px 24px rgba(0, 0, 0, 0.05)");

        add(card);
    }

    private void openForgotPasswordDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Reset user password");
        dialog.setWidth("min(460px, 95vw)");

        Tab requestTab = new Tab("Request reset");
        Tab completeTab = new Tab("Enter reset code");
        Tabs tabs = new Tabs(requestTab, completeTab);
        tabs.setWidthFull();

        // ── Tab 1: Request Reset ──────────────────────────────────────
        Paragraph requestNote = new Paragraph(
                "Available for Creator and Contributor accounts only. An administrator will review your request and issue a one-time reset code."
        );
        requestNote.getStyle()
                .set("margin", "0")
                .set("font-size", "13px")
                .set("line-height", "20px")
                .set("color", UiComponents.COLOR_TEXT_SECONDARY);

        EmailField reqEmailField = new EmailField("Account email");
        reqEmailField.setRequired(true);
        reqEmailField.setWidthFull();

        TextField reasonField = new TextField("Reason (optional)");
        reasonField.setMaxLength(200);
        reasonField.setWidthFull();

        FormLayout requestForm = new FormLayout(reqEmailField, reasonField);
        requestForm.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));

        VerticalLayout requestPanel = new VerticalLayout(requestNote, requestForm);
        requestPanel.setPadding(false);
        requestPanel.setSpacing(false);
        requestPanel.getStyle().set("gap", "12px").set("margin-top", "12px");

        // ── Tab 2: Complete Reset with Admin-Issued Code ──────────────
        Paragraph codeNote = new Paragraph(
                "Enter your email and the 8-character code provided by an administrator."
        );
        codeNote.getStyle()
                .set("margin", "0")
                .set("font-size", "13px")
                .set("line-height", "20px")
                .set("color", UiComponents.COLOR_TEXT_SECONDARY);

        EmailField codeEmailField = new EmailField("Account email");
        codeEmailField.setRequired(true);
        codeEmailField.setWidthFull();

        TextField codeField = new TextField("One-time reset code");
        codeField.setRequired(true);
        codeField.setPlaceholder("8-character code");
        codeField.setWidthFull();

        PasswordField newPasswordField = new PasswordField("New password");
        newPasswordField.setRequired(true);
        newPasswordField.setMinLength(4);
        newPasswordField.setWidthFull();

        PasswordField confirmPasswordField = new PasswordField("Confirm password");
        confirmPasswordField.setRequired(true);
        confirmPasswordField.setWidthFull();

        FormLayout codeForm = new FormLayout(codeEmailField, codeField, newPasswordField, confirmPasswordField);
        codeForm.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));

        VerticalLayout codePanel = new VerticalLayout(codeNote, codeForm);
        codePanel.setPadding(false);
        codePanel.setSpacing(false);
        codePanel.getStyle().set("gap", "12px").set("margin-top", "12px");
        codePanel.setVisible(false);

        Button submitRequestBtn = new Button("Submit request", e -> {
            if (reqEmailField.isEmpty()) {
                Notification.show("Please enter your account email", 3000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                passwordResetService.requestReset(reqEmailField.getValue(), reasonField.getValue());
                Notification.show(
                        "If an eligible user account matches that email, a reset request has been submitted for admin approval",
                        4500, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                codeEmailField.setValue(reqEmailField.getValue().trim());
                tabs.setSelectedTab(completeTab);
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        submitRequestBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button applyResetBtn = new Button("Update password", e -> {
            if (codeEmailField.isEmpty() || codeField.isEmpty() || newPasswordField.isEmpty()) {
                Notification.show("Please fill in all required fields", 3000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            if (!newPasswordField.getValue().equals(confirmPasswordField.getValue())) {
                Notification.show("Passwords do not match", 3000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                passwordResetService.completeReset(
                        codeEmailField.getValue(),
                        codeField.getValue(),
                        newPasswordField.getValue()
                );
                Notification.show("Password updated. You can now sign in", 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                dialog.close();
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        applyResetBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        applyResetBtn.setVisible(false);

        tabs.addSelectedChangeListener(event -> {
            boolean isRequest = event.getSelectedTab() == requestTab;
            requestPanel.setVisible(isRequest);
            submitRequestBtn.setVisible(isRequest);
            codePanel.setVisible(!isRequest);
            applyResetBtn.setVisible(!isRequest);
        });

        VerticalLayout body = new VerticalLayout(tabs, requestPanel, codePanel);
        body.setPadding(false);
        body.setSpacing(false);
        dialog.add(body);

        Button cancelBtn = new Button("Cancel", e -> dialog.close());
        dialog.getFooter().add(cancelBtn, submitRequestBtn, applyResetBtn);
        dialog.open();
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        if (event.getLocation().getQueryParameters().getParameters()
                .containsKey("error")) {
            loginForm.setError(true);
        }
    }
}
