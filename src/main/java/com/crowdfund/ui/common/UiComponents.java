package com.crowdfund.ui.common;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

/**
 * Shared UI component builders following a quiet neutral palette,
 * 4px spacing rhythm, and restrained single-accent hierarchy.
 */
public final class UiComponents {

    public static final String COLOR_BG_PAGE = "#FAFAFA";
    public static final String COLOR_SURFACE = "#FFFFFF";
    public static final String COLOR_HAIRLINE = "rgba(23, 23, 23, 0.08)";
    public static final String COLOR_TEXT_PRIMARY = "#171717";
    public static final String COLOR_TEXT_SECONDARY = "#525252";
    public static final String COLOR_TEXT_MUTED = "#737373";
    public static final String COLOR_ACCENT = "#1D4ED8";
    public static final String COLOR_POSITIVE = "#16A34A";
    public static final String COLOR_WARNING = "#D97706";

    private UiComponents() {
    }

    public static void configureDashboardLayout(VerticalLayout layout) {
        layout.setPadding(false);
        layout.setSpacing(false);
        layout.setWidthFull();
        layout.getStyle()
                .set("max-width", "1440px")
                .set("padding", "24px 32px")
                .set("gap", "24px")
                .set("box-sizing", "border-box");
    }

    public static VerticalLayout createPageHeader(String title, String subtitle) {
        H2 heading = new H2(title);
        heading.getStyle()
                .set("margin", "0")
                .set("font-size", "24px")
                .set("line-height", "1.2")
                .set("font-weight", "500")
                .set("color", COLOR_TEXT_PRIMARY);

        VerticalLayout header = new VerticalLayout(heading);
        header.setPadding(false);
        header.setSpacing(false);
        header.getStyle().set("gap", "4px");

        if (subtitle != null && !subtitle.isBlank()) {
            Paragraph sub = new Paragraph(subtitle);
            sub.getStyle()
                    .set("margin", "0")
                    .set("color", COLOR_TEXT_SECONDARY)
                    .set("font-size", "14px")
                    .set("line-height", "20px")
                    .set("font-weight", "400");
            header.add(sub);
        }
        return header;
    }

    public static Div createStatCard(String label, String value) {
        return createStatCard(label, value, COLOR_TEXT_PRIMARY);
    }

    public static Div createStatCard(String label, String value, String valueColor) {
        Span labelText = new Span(label);
        labelText.getStyle()
                .set("display", "block")
                .set("color", COLOR_TEXT_SECONDARY)
                .set("font-size", "13px")
                .set("line-height", "20px")
                .set("font-weight", "400");

        H3 valueText = new H3(value);
        valueText.getStyle()
                .set("margin", "8px 0 0 0")
                .set("color", valueColor)
                .set("font-size", "28px")
                .set("line-height", "1")
                .set("font-weight", "500")
                .set("font-variant-numeric", "tabular-nums");

        Div card = new Div(labelText, valueText);
        card.getStyle()
                .set("background", COLOR_SURFACE)
                .set("border", "1px solid " + COLOR_HAIRLINE)
                .set("border-radius", "12px")
                .set("padding", "20px 24px")
                .set("box-shadow", "0 1px 2px rgba(0, 0, 0, 0.04)")
                .set("min-width", "180px")
                .set("flex", "1")
                .set("box-sizing", "border-box");
        return card;
    }

    public static Div createProgressBar(int progressPercent, String height) {
        int clamped = Math.max(0, Math.min(progressPercent, 100));
        String fillColor = progressPercent >= 100 ? COLOR_POSITIVE : COLOR_ACCENT;

        Div bar = new Div();
        bar.getStyle()
                .set("background", COLOR_HAIRLINE)
                .set("border-radius", "999px")
                .set("height", height)
                .set("width", "100%")
                .set("overflow", "hidden");

        Div fill = new Div();
        fill.getStyle()
                .set("background", fillColor)
                .set("border-radius", "999px")
                .set("height", "100%")
                .set("width", clamped + "%")
                .set("transition", "opacity 160ms cubic-bezier(0.22, 1, 0.36, 1)");
        bar.add(fill);
        return bar;
    }

    public static Div createEmptyState(String message, String actionLabel, Runnable onAction) {
        Div emptyCard = new Div();
        emptyCard.getStyle()
                .set("background", COLOR_SURFACE)
                .set("border", "1px solid " + COLOR_HAIRLINE)
                .set("border-radius", "12px")
                .set("padding", "24px")
                .set("width", "100%")
                .set("box-sizing", "border-box");

        Paragraph msg = new Paragraph(message);
        msg.getStyle()
                .set("margin", "0 0 16px 0")
                .set("color", COLOR_TEXT_SECONDARY)
                .set("font-size", "14px")
                .set("line-height", "20px");
        emptyCard.add(msg);

        if (actionLabel != null && onAction != null) {
            Button btn = new Button(actionLabel, e -> onAction.run());
            btn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            emptyCard.add(btn);
        }
        return emptyCard;
    }
}
