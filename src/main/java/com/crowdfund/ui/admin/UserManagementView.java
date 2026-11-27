package com.crowdfund.ui.admin;

import com.crowdfund.entity.PasswordResetRequest;
import com.crowdfund.entity.ResetRequestStatus;
import com.crowdfund.entity.Role;
import com.crowdfund.entity.User;
import com.crowdfund.security.AuthenticatedUser;
import com.crowdfund.service.PasswordResetService;
import com.crowdfund.service.UserService;
import com.crowdfund.ui.common.MainLayout;
import com.crowdfund.ui.common.UiComponents;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

import java.time.format.DateTimeFormatter;

/**
 * Full CRUD for managing platform users and approving non-admin password reset requests.
 */
@Route(value = "admin/users", layout = MainLayout.class)
@PageTitle("User Management | CrowdFund")
@RolesAllowed("ADMIN")
public class UserManagementView extends VerticalLayout {

    private final UserService userService;
    private final PasswordResetService passwordResetService;
    private final AuthenticatedUser authenticatedUser;
    private final Grid<User> grid = new Grid<>(User.class, false);
    private final Grid<PasswordResetRequest> resetGrid = new Grid<>(PasswordResetRequest.class, false);
    private final TextField searchField = new TextField();

    public UserManagementView(UserService userService,
                              PasswordResetService passwordResetService,
                              AuthenticatedUser authenticatedUser) {
        this.userService = userService;
        this.passwordResetService = passwordResetService;
        this.authenticatedUser = authenticatedUser;

        setPadding(true);
        setSpacing(true);

        H2 heading = new H2("User Management");

        // Toolbar
        searchField.setPlaceholder("Search by name or email");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.addValueChangeListener(e -> refreshGrid());

        Button addBtn = new Button("Add User", VaadinIcon.PLUS.create());
        addBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        addBtn.addClickListener(e -> openUserDialog(null));

        HorizontalLayout toolbar = new HorizontalLayout(searchField, addBtn);
        toolbar.setWidthFull();
        toolbar.expand(searchField);

        configureGrid();
        refreshGrid();

        H3 resetHeading = new H3("Password Reset Requests (Creators & Contributors)");
        resetHeading.getStyle().set("margin", "16px 0 0 0").set("font-weight", "500");

        Paragraph resetNote = new Paragraph("Approve requests to issue a 30-minute one-time reset code. Administrator accounts cannot use this flow.");
        resetNote.getStyle().set("margin", "0").set("font-size", "13px").set("color", UiComponents.COLOR_TEXT_SECONDARY);

        configureResetGrid();
        refreshResetGrid();

        add(heading, toolbar, grid, resetHeading, resetNote, resetGrid);
    }

    private void configureGrid() {
        grid.addColumn(User::getId).setHeader("ID").setWidth("60px").setFlexGrow(0);
        grid.addColumn(User::getName).setHeader("Name").setSortable(true);
        grid.addColumn(User::getEmail).setHeader("Email").setSortable(true);
        grid.addColumn(new ComponentRenderer<>(user -> {
            Span badge = new Span(user.getRole().name());
            badge.getElement().getThemeList().add("badge");
            switch (user.getRole()) {
                case ADMIN -> badge.getElement().getThemeList().add("error");
                case CREATOR -> badge.getElement().getThemeList().add("success");
                case CONTRIBUTOR -> badge.getElement().getThemeList().add("contrast");
            }
            return badge;
        })).setHeader("Role").setWidth("120px");
        grid.addColumn(new ComponentRenderer<>(user -> {
            Span badge = new Span(user.isActive() ? "Active" : "Inactive");
            badge.getElement().getThemeList().add("badge");
            if (!user.isActive()) {
                badge.getElement().getThemeList().add("error");
            }
            return badge;
        })).setHeader("Status").setWidth("100px");
        grid.addColumn(user -> user.getCreatedAt() != null
                ? user.getCreatedAt().format(DateTimeFormatter.ofPattern("dd MMM yyyy"))
                : "").setHeader("Joined").setWidth("120px");
        grid.addColumn(new ComponentRenderer<>(user -> {
            Button editBtn = new Button(VaadinIcon.EDIT.create());
            editBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            editBtn.addClickListener(e -> openUserDialog(user));

            Button deleteBtn = new Button(VaadinIcon.TRASH.create());
            deleteBtn.addThemeVariants(ButtonVariant.LUMO_SMALL,
                    ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);
            deleteBtn.addClickListener(e -> confirmDelete(user));

            return new HorizontalLayout(editBtn, deleteBtn);
        })).setHeader("Actions").setWidth("120px");

        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        grid.setWidthFull();
        grid.setPageSize(20);
    }

    private void configureResetGrid() {
        resetGrid.addColumn(req -> req.getRequestedAt() != null
                ? req.getRequestedAt().format(DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm"))
                : "-").setHeader("Requested").setWidth("150px");
        resetGrid.addColumn(req -> req.getUser() != null
                ? req.getUser().getName() + " (" + req.getUser().getEmail() + ")"
                : "-").setHeader("User").setWidth("240px");
        resetGrid.addColumn(req -> req.getUser() != null ? req.getUser().getRole().name() : "-")
                .setHeader("Role").setWidth("120px");
        resetGrid.addColumn(req -> req.getReason() != null && !req.getReason().isBlank() ? req.getReason() : "-")
                .setHeader("Reason");
        resetGrid.addColumn(new ComponentRenderer<>(req -> {
            Span badge = new Span(req.getStatus().name());
            badge.getElement().getThemeList().add("badge small");
            switch (req.getStatus()) {
                case PENDING -> badge.getElement().getThemeList().add("contrast");
                case APPROVED -> badge.getElement().getThemeList().add("primary");
                case COMPLETED -> badge.getElement().getThemeList().add("success");
                case REJECTED -> badge.getElement().getThemeList().add("error");
            }
            return badge;
        })).setHeader("Status").setWidth("120px");
        resetGrid.addColumn(new ComponentRenderer<>(req -> {
            if (req.getStatus() != ResetRequestStatus.PENDING) {
                return new Span("-");
            }
            Button approveBtn = new Button("Approve & Issue Code", VaadinIcon.CHECK.create());
            approveBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
            approveBtn.addClickListener(e -> handleApproveReset(req));

            Button rejectBtn = new Button("Reject", VaadinIcon.CLOSE.create());
            rejectBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
            rejectBtn.addClickListener(e -> handleRejectReset(req));

            HorizontalLayout actions = new HorizontalLayout(approveBtn, rejectBtn);
            actions.setSpacing(true);
            return actions;
        })).setHeader("Actions").setAutoWidth(true);

        resetGrid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        resetGrid.setWidthFull();
        resetGrid.setAllRowsVisible(true);
    }

    private void handleApproveReset(PasswordResetRequest req) {
        try {
            User admin = authenticatedUser.get().orElseThrow();
            String code = passwordResetService.approveRequest(req.getId(), admin);
            refreshResetGrid();
            openIssuedCodeDialog(req.getUser().getEmail(), code);
        } catch (Exception ex) {
            Notification.show(ex.getMessage(), 4000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void handleRejectReset(PasswordResetRequest req) {
        try {
            User admin = authenticatedUser.get().orElseThrow();
            passwordResetService.rejectRequest(req.getId(), admin);
            Notification.show("Password reset request rejected", 3000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_CONTRAST);
            refreshResetGrid();
        } catch (Exception ex) {
            Notification.show(ex.getMessage(), 4000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void openIssuedCodeDialog(String email, String code) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("One-Time Reset Code Issued");
        dialog.setWidth("min(440px, 95vw)");

        Paragraph info = new Paragraph("Share this code with " + email + ". It expires in 30 minutes and will not be displayed again.");
        info.getStyle().set("margin", "0").set("font-size", "14px").set("color", UiComponents.COLOR_TEXT_SECONDARY);

        Span codeText = new Span(code);
        codeText.getStyle()
                .set("font-family", "monospace")
                .set("font-size", "22px")
                .set("font-weight", "600")
                .set("letter-spacing", "2px")
                .set("color", UiComponents.COLOR_TEXT_PRIMARY);

        Button copyBtn = new Button("Copy", VaadinIcon.COPY.create(), e -> {
            UI.getCurrent().getPage().executeJs("navigator.clipboard.writeText($0)", code);
            Notification.show("Reset code copied", 2000, Notification.Position.BOTTOM_CENTER)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        copyBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);

        HorizontalLayout codeBox = new HorizontalLayout(codeText, copyBtn);
        codeBox.setWidthFull();
        codeBox.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        codeBox.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        codeBox.getStyle()
                .set("background", UiComponents.COLOR_BG_PAGE)
                .set("border", "1px solid " + UiComponents.COLOR_HAIRLINE)
                .set("border-radius", "8px")
                .set("padding", "12px 16px");

        VerticalLayout content = new VerticalLayout(info, codeBox);
        content.setPadding(false);
        content.setSpacing(false);
        content.getStyle().set("gap", "16px");
        dialog.add(content);

        Button closeBtn = new Button("Done", e -> dialog.close());
        closeBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(closeBtn);
        dialog.open();
    }

    private void refreshGrid() {
        String search = searchField.getValue();
        if (search != null && !search.isBlank()) {
            grid.setItems(userService.search(search,
                    org.springframework.data.domain.Pageable.unpaged()).getContent());
        } else {
            grid.setItems(userService.findAll());
        }
    }

    private void refreshResetGrid() {
        resetGrid.setItems(passwordResetService.findAllRequests());
    }

    private void openUserDialog(User existing) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(existing == null ? "Create User" : "Edit User");
        dialog.setWidth("450px");

        TextField nameField = new TextField("Full Name");
        nameField.setWidthFull();
        nameField.setValue(existing != null ? existing.getName() : "");

        EmailField emailField = new EmailField("Email");
        emailField.setWidthFull();
        emailField.setValue(existing != null ? existing.getEmail() : "");

        PasswordField passwordField = new PasswordField(
                existing == null ? "Password" : "New Password (leave blank to keep)");
        passwordField.setWidthFull();

        ComboBox<Role> roleBox = new ComboBox<>("Role");
        roleBox.setItems(Role.values());
        roleBox.setWidthFull();
        if (existing != null) roleBox.setValue(existing.getRole());

        FormLayout form = new FormLayout(nameField, emailField, passwordField, roleBox);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));
        dialog.add(form);

        Button saveBtn = new Button("Save", event -> {
            try {
                User admin = authenticatedUser.get().orElseThrow();
                if (existing == null) {
                    userService.createUser(nameField.getValue().trim(),
                            emailField.getValue().trim(),
                            passwordField.getValue(),
                            roleBox.getValue(), admin);
                    Notification.show("User created successfully",
                            3000, Notification.Position.MIDDLE)
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                } else {
                    userService.updateUser(existing.getId(),
                            nameField.getValue().trim(),
                            emailField.getValue().trim(),
                            passwordField.getValue().isBlank() ? null : passwordField.getValue(),
                            roleBox.getValue(), admin);
                    Notification.show("User updated successfully",
                            3000, Notification.Position.MIDDLE)
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                }
                dialog.close();
                refreshGrid();
            } catch (Exception e) {
                Notification.show(e.getMessage(),
                        4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button cancelBtn = new Button("Cancel", e -> dialog.close());
        dialog.getFooter().add(cancelBtn, saveBtn);
        dialog.open();
    }

    private void confirmDelete(User user) {
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader("Delete User");
        dialog.setText("Are you sure you want to delete " + user.getName() +
                "? Users with contributions will be deactivated instead.");
        dialog.setCancelable(true);
        dialog.setConfirmText("Delete");
        dialog.setConfirmButtonTheme("error primary");
        dialog.addConfirmListener(e -> {
            try {
                User admin = authenticatedUser.get().orElseThrow();
                userService.deleteUser(user.getId(), admin);
                Notification.show("User deleted/deactivated",
                        3000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshGrid();
            } catch (Exception ex) {
                Notification.show(ex.getMessage(),
                        4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        dialog.open();
    }
}
