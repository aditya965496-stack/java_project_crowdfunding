package com.crowdfund.ui.contributor;

import com.crowdfund.controller.PaymentProofController;
import com.crowdfund.entity.Campaign;
import com.crowdfund.entity.User;
import com.crowdfund.security.AuthenticatedUser;
import com.crowdfund.service.CampaignService;
import com.crowdfund.service.ContributionService;
import com.crowdfund.service.FileUploadService;
import com.crowdfund.service.SystemSettingService;
import com.crowdfund.ui.common.MainLayout;
import com.crowdfund.ui.common.UiComponents;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MemoryBuffer;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.data.domain.Pageable;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Browse active campaigns and contribute to them via UPI payment.
 * Contributor transfers funds to UPI ID: adityalive49@oksbi, uploads payment screenshot,
 * and enters UTR number for verification by admin.
 */
@Route(value = "contributor/browse", layout = MainLayout.class)
@PageTitle("Browse Campaigns | CrowdFund")
@RolesAllowed("CONTRIBUTOR")
public class BrowseCampaignsView extends VerticalLayout {

    public static final String UPI_ID = "adityalive49@oksbi";

    private final CampaignService campaignService;
    private final ContributionService contributionService;
    private final SystemSettingService settingService;
    private final FileUploadService fileUploadService;
    private final AuthenticatedUser authenticatedUser;
    private final Grid<Campaign> grid = new Grid<>(Campaign.class, false);
    private final TextField searchField = new TextField();
    private final ComboBox<String> categoryFilter = new ComboBox<>();

    public BrowseCampaignsView(CampaignService campaignService,
                               ContributionService contributionService,
                               SystemSettingService settingService,
                               FileUploadService fileUploadService,
                               AuthenticatedUser authenticatedUser) {
        this.campaignService = campaignService;
        this.contributionService = contributionService;
        this.settingService = settingService;
        this.fileUploadService = fileUploadService;
        this.authenticatedUser = authenticatedUser;

        UiComponents.configureDashboardLayout(this);

        VerticalLayout header = UiComponents.createPageHeader(
                "Browse Active Campaigns",
                "Inspect campaign details and contribute via UPI"
        );

        searchField.setPlaceholder("Search");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidthFull();
        searchField.setMaxWidth("360px");
        searchField.addValueChangeListener(e -> refreshGrid());

        categoryFilter.setPlaceholder("All categories");
        categoryFilter.setClearButtonVisible(true);
        categoryFilter.setWidth("200px");
        categoryFilter.addValueChangeListener(e -> refreshGrid());

        HorizontalLayout filterBar = new HorizontalLayout(searchField, categoryFilter);
        filterBar.setWidthFull();
        filterBar.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        filterBar.setSpacing(false);
        filterBar.getStyle().set("flex-wrap", "wrap").set("gap", "12px");

        configureGrid();
        refreshCategoryOptions();
        refreshGrid();

        add(header, filterBar, grid);
    }

    private void configureGrid() {
        grid.addColumn(new ComponentRenderer<>(c -> {
            if (c.getImageUrl() != null && !c.getImageUrl().isBlank()) {
                Image img = new Image(c.getImageUrl(), c.getTitle());
                img.setWidth("48px");
                img.setHeight("48px");
                img.getStyle().set("border-radius", "6px").set("object-fit", "cover");
                return img;
            }
            com.vaadin.flow.component.icon.Icon placeholder = VaadinIcon.PICTURE.create();
            placeholder.setSize("18px");
            placeholder.getStyle().set("color", UiComponents.COLOR_TEXT_MUTED);
            return placeholder;
        })).setHeader("Image").setWidth("70px").setFlexGrow(0);

        grid.addColumn(Campaign::getTitle).setHeader("Title").setSortable(true);
        grid.addColumn(c -> c.getCategory() != null ? c.getCategory() : "").setHeader("Category");
        grid.addColumn(c -> c.getCreator() != null ? c.getCreator().getName() : "").setHeader("Creator");
        grid.addColumn(c -> "₹" + c.getGoalAmount().toPlainString()).setHeader("Goal");
        grid.addColumn(c -> "₹" + c.getRaisedAmount().toPlainString()).setHeader("Raised");
        grid.addColumn(new ComponentRenderer<>(c -> {
            int progress = c.getProgressPercentage();
            Div bar = UiComponents.createProgressBar(progress, "6px");
            bar.setWidth("90px");
            Span pct = new Span(progress + "%");
            pct.getStyle().set("font-size", "var(--lumo-font-size-xs)")
                    .set("color", "var(--lumo-secondary-text-color)");
            VerticalLayout layout = new VerticalLayout(bar, pct);
            layout.setPadding(false);
            layout.setSpacing(false);
            return layout;
        })).setHeader("Progress");
        grid.addColumn(c -> c.getDeadline().format(DateTimeFormatter.ofPattern("dd MMM yyyy")))
                .setHeader("Deadline");
        grid.addColumn(new ComponentRenderer<>(campaign -> {
            Button detailsBtn = new Button("Details", VaadinIcon.INFO_CIRCLE_O.create());
            detailsBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
            detailsBtn.addClickListener(e -> openCampaignDetailsDialog(campaign));

            Button contributeBtn = new Button("Contribute", VaadinIcon.MONEY_DEPOSIT.create());
            contributeBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
            contributeBtn.addClickListener(e -> openUpiPaymentDialog(campaign));

            HorizontalLayout actions = new HorizontalLayout(detailsBtn, contributeBtn);
            actions.setSpacing(true);
            return actions;
        })).setHeader("Action").setAutoWidth(true);

        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        grid.setWidthFull();
    }

    private void refreshCategoryOptions() {
        java.util.List<String> categories = campaignService.findPublicCampaigns(Pageable.unpaged())
                .getContent().stream()
                .map(Campaign::getCategory)
                .filter(cat -> cat != null && !cat.isBlank())
                .distinct()
                .sorted()
                .toList();
        categoryFilter.setItems(categories);
    }

    private void refreshGrid() {
        String search = searchField.getValue();
        String selectedCategory = categoryFilter.getValue();
        java.util.List<Campaign> items = campaignService.searchActiveCampaigns(search, Pageable.unpaged()).getContent();
        if (selectedCategory != null && !selectedCategory.isBlank()) {
            items = items.stream()
                    .filter(c -> selectedCategory.equalsIgnoreCase(c.getCategory()))
                    .toList();
        }
        grid.setItems(items);
    }

    private void openCampaignDetailsDialog(Campaign campaign) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(campaign.getTitle());
        dialog.setWidth("min(560px, 95vw)");

        VerticalLayout content = new VerticalLayout();
        content.setPadding(false);
        content.setSpacing(true);

        if (campaign.getImageUrl() != null && !campaign.getImageUrl().isBlank()) {
            Image cover = new Image(campaign.getImageUrl(), campaign.getTitle());
            cover.setWidthFull();
            cover.getStyle()
                    .set("max-height", "220px")
                    .set("object-fit", "cover")
                    .set("border-radius", "8px");
            content.add(cover);
        }

        Span meta = new Span("Category: " + (campaign.getCategory() != null ? campaign.getCategory() : "General")
                + " • Creator: " + (campaign.getCreator() != null ? campaign.getCreator().getName() : "N/A")
                + " • Deadline: " + campaign.getDeadline().format(DateTimeFormatter.ofPattern("dd MMM yyyy")));
        meta.getStyle()
                .set("font-size", "var(--lumo-font-size-s)")
                .set("color", "var(--lumo-secondary-text-color)");

        int progress = campaign.getProgressPercentage();
        Div progressBar = UiComponents.createProgressBar(progress, "10px");
        Span fundingText = new Span("₹" + campaign.getRaisedAmount().toPlainString()
                + " raised of ₹" + campaign.getGoalAmount().toPlainString()
                + " (" + progress + "%)");
        fundingText.getStyle().set("font-weight", "600");

        Paragraph desc = new Paragraph(campaign.getDescription());
        desc.getStyle().set("white-space", "pre-wrap").set("margin", "var(--lumo-space-xs) 0 0 0");

        content.add(meta, fundingText, progressBar, desc);
        dialog.add(content);

        Button closeBtn = new Button("Close", e -> dialog.close());
        Button payBtn = new Button("Pay & Contribute", VaadinIcon.MONEY_DEPOSIT.create(), e -> {
            dialog.close();
            openUpiPaymentDialog(campaign);
        });
        payBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(closeBtn, payBtn);
        dialog.open();
    }

    /**
     * Dialog for UPI Payment with UPI ID adityalive49@oksbi, UTR input, and payment screenshot proof.
     */
    private void openUpiPaymentDialog(Campaign campaign) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Support: " + campaign.getTitle());
        dialog.setWidth("min(520px, 96vw)");

        BigDecimal minAmount = settingService.getMinContributionAmount();

        NumberField amountField = new NumberField("1. Contribution Amount (₹)");
        amountField.setMin(minAmount.doubleValue());
        amountField.setValue(Math.max(500.0, minAmount.doubleValue()));
        amountField.setStep(10);
        amountField.setWidthFull();
        amountField.setHelperText("Minimum amount: ₹" + minAmount.toPlainString());

        // UPI Payment Info Box
        Div upiCard = new Div();
        upiCard.getStyle()
                .set("background", "#f0fdf4")
                .set("border", "1px solid #bbf7d0")
                .set("border-radius", "8px")
                .set("padding", "14px")
                .set("margin-top", "10px");

        Span upiTitle = new Span("2. Pay via UPI to Official ID:");
        upiTitle.getStyle().set("font-weight", "600").set("color", "#166534").set("display", "block");

        String targetUpiId = contributionService.getConfiguredUpiId();
        H3 upiIdText = new H3(targetUpiId);
        upiIdText.getStyle()
                .set("margin", "6px 0")
                .set("color", "#15803d")
                .set("font-family", "monospace")
                .set("letter-spacing", "0.5px");

        Button copyBtn = new Button("Copy UPI ID", VaadinIcon.COPY.create());
        copyBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        copyBtn.addClickListener(e -> {
            UI.getCurrent().getPage().executeJs("navigator.clipboard.writeText($0)", targetUpiId);
            Notification.show("UPI ID copied: " + targetUpiId, 2500, Notification.Position.BOTTOM_CENTER)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });

        HorizontalLayout upiRow = new HorizontalLayout(upiIdText, copyBtn);
        upiRow.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);

        Paragraph instructions = new Paragraph("• Pay using Google Pay, PhonePe, Paytm, or BHIM.\n• After payment, enter your 12-digit UTR/Ref No. and upload the payment screenshot below.");
        instructions.getStyle().set("font-size", "12px").set("color", "#1e3a8a").set("margin", "6px 0 0 0").set("white-space", "pre-line");

        upiCard.add(upiTitle, upiRow, instructions);

        // UTR Field
        TextField utrField = new TextField("3. UPI Transaction Reference / UTR Number");
        utrField.setPlaceholder("e.g. 428719283741 (12 digits)");
        utrField.setRequired(true);
        utrField.setWidthFull();
        utrField.setHelperText("Found in your UPI app payment receipt / SMS");

        // Screenshot Upload
        AtomicReference<String> screenshotPathRef = new AtomicReference<>(null);
        MemoryBuffer buffer = new MemoryBuffer();
        Upload upload = new Upload(buffer);
        upload.setAcceptedFileTypes("image/jpeg", "image/png", "image/webp", ".jpg", ".jpeg", ".png", ".webp");
        upload.setMaxFileSize(5 * 1024 * 1024);
        upload.setWidthFull();

        Span uploadLabel = new Span("4. Upload Payment Screenshot (Proof)");
        uploadLabel.getStyle().set("font-weight", "600").set("font-size", "var(--lumo-font-size-s)");

        Span uploadStatus = new Span("Upload screenshot (Max 5MB - JPG, PNG, WebP)");
        uploadStatus.getStyle().set("font-size", "12px").set("color", "var(--lumo-secondary-text-color)");

        Image previewImage = new Image();
        previewImage.setMaxHeight("120px");
        previewImage.setVisible(false);
        previewImage.getStyle().set("border-radius", "6px").set("border", "1px solid #e2e8f0").set("margin-top", "6px");

        upload.addSucceededListener(event -> {
            try (InputStream is = buffer.getInputStream()) {
                String savedPath = fileUploadService.storePaymentScreenshot(
                        is,
                        event.getFileName(),
                        event.getMIMEType(),
                        event.getContentLength()
                );
                screenshotPathRef.set(savedPath);
                registerPendingProofInSession(savedPath);
                uploadStatus.setText("✓ Screenshot uploaded: " + event.getFileName());
                uploadStatus.getStyle().set("color", "var(--lumo-success-color)");
                previewImage.setSrc(savedPath);
                previewImage.setVisible(true);
            } catch (Exception ex) {
                Notification.show("Screenshot upload failed: " + ex.getMessage(), 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        upload.addFileRejectedListener(event -> {
            Notification.show("File rejected: " + event.getErrorMessage(), 4000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        });

        VerticalLayout uploadLayout = new VerticalLayout(uploadLabel, upload, uploadStatus, previewImage);
        uploadLayout.setPadding(false);
        uploadLayout.setSpacing(false);

        VerticalLayout content = new VerticalLayout(amountField, upiCard, utrField, uploadLayout);
        content.setPadding(false);
        content.setSpacing(true);
        dialog.add(content);

        Button submitBtn = new Button("Submit for Admin Verification");
        submitBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        submitBtn.setDisableOnClick(true);

        submitBtn.addClickListener(e -> {
            Double enteredAmount = amountField.getValue();
            if (enteredAmount == null || utrField.isEmpty()) {
                Notification.show("Please enter the contribution amount and UTR number",
                        3500, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                submitBtn.setEnabled(true);
                return;
            }

            if (screenshotPathRef.get() == null) {
                Notification.show("Please upload the payment screenshot proof before submitting",
                        3500, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                submitBtn.setEnabled(true);
                return;
            }

            try {
                User contributor = authenticatedUser.get().orElseThrow();
                contributionService.submitUpiContribution(
                        campaign.getId(),
                        contributor,
                        BigDecimal.valueOf(enteredAmount),
                        utrField.getValue().trim(),
                        screenshotPathRef.get()
                );

                Notification.show("Payment submitted successfully! Admin will verify your UTR and screenshot shortly.",
                        5000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                dialog.close();
                refreshGrid();
            } catch (Exception ex) {
                submitBtn.setEnabled(true);
                Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        Button cancelBtn = new Button("Cancel", e -> dialog.close());
        dialog.getFooter().add(cancelBtn, submitBtn);
        dialog.open();
    }

    @SuppressWarnings("unchecked")
    private void registerPendingProofInSession(String proofPath) {
        VaadinServletRequest req = VaadinServletRequest.getCurrent();
        if (req == null) {
            return;
        }
        var session = req.getHttpServletRequest().getSession(true);
        java.util.Set<String> pending = (java.util.Set<String>) session.getAttribute(
                PaymentProofController.SESSION_PENDING_PROOFS_KEY);
        if (pending == null) {
            pending = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
            session.setAttribute(PaymentProofController.SESSION_PENDING_PROOFS_KEY, pending);
        }
        pending.add(proofPath);
    }
}
