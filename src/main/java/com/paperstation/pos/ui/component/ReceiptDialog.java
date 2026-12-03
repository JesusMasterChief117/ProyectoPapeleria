package com.paperstation.pos.ui.component;

import com.paperstation.pos.model.CartItem;
import com.paperstation.pos.model.Order;
import com.paperstation.pos.service.CartTotals;
import com.paperstation.pos.service.ReceiptFormatter;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Ventana de ticket de PaperStation: muestra el detalle de una compra (artículos, cantidades,
 * precios e importes) con el desglose de subtotal, descuento, IVA y total.
 *
 * <p>Se usa tanto al confirmar un cobro ({@link #showOrder}) como en la vista previa del carrito
 * ({@link #showPreview}). Es autocontenida: los estilos van en línea y reutiliza las hojas de
 * estilo de la ventana propietaria para heredar la tipografía de la aplicación.</p>
 */
public final class ReceiptDialog {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm", Locale.of("es", "MX"));

    /** Con más de este número de partidas, el detalle se vuelve desplazable. */
    private static final int MAX_LINES_WITHOUT_SCROLL = 6;

    private static final String INK = "#0C2340";
    private static final String INK_MUTED = "#6882A6";
    private static final String BORDER = "#D6E2F0";

    /** Línea de detalle del ticket. */
    private record Line(int quantity, String name, BigDecimal unitPrice, BigDecimal lineTotal) {}

    private ReceiptDialog() {
    }

    /** Ticket definitivo de una venta cobrada. */
    public static void showOrder(Window owner, String registerId, String orderLabel, Order order, String plainText) {
        List<Line> lines = order.items().stream()
                .map(i -> new Line(i.quantity(), i.product().name(), i.unitPrice(), i.lineTotal()))
                .toList();
        show(owner, true,
                "Cobro registrado",
                "Orden #" + orderLabel + " · Folio " + order.orderId(),
                safe(registerId) + " · Cajero: " + order.cashierName() + " · " + order.date().format(DATE_FORMAT),
                lines, order.totals(), plainText);
    }

    /** Vista previa del ticket con los artículos actuales del carrito. */
    public static void showPreview(Window owner, String registerId, String orderNumberText,
                                   LocalDateTime date, List<CartItem> items, CartTotals totals, String plainText) {
        List<Line> lines = items.stream()
                .map(i -> new Line(i.getQuantity(), i.getProductName(), i.unitPrice(), i.getTotal()))
                .toList();
        show(owner, false,
                "Vista previa del ticket",
                orderNumberText != null ? orderNumberText : "Orden en curso",
                safe(registerId) + " · " + (date != null ? date : LocalDateTime.now()).format(DATE_FORMAT),
                lines, totals, plainText);
    }

    // ------------------------------------------------------------------ construcción

    private static void show(Window owner, boolean paid, String title, String subtitle, String meta,
                             List<Line> lines, CartTotals totals, String plainText) {
        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }
        stage.setTitle(title);
        stage.setResizable(false);

        VBox root = new VBox(0.0);
        root.setPrefWidth(500.0);
        root.setStyle("-fx-background-color: white;");

        root.getChildren().add(buildHeader(paid, title, subtitle));
        VBox card = buildTicketCard(meta, lines, totals);
        VBox.setMargin(card, new Insets(0.0, 22.0, 0.0, 22.0));
        root.getChildren().add(card);

        int units = lines.stream().mapToInt(Line::quantity).sum();
        Button btnOk = new Button("Aceptar");
        root.getChildren().add(buildFooter(stage, btnOk, units, lines.size(), plainText));

        Scene scene = new Scene(root);
        if (owner != null && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                stage.close();
            }
        });
        stage.setScene(scene);
        stage.setOnShown(e -> btnOk.requestFocus());
        stage.showAndWait();
    }

    private static HBox buildHeader(boolean paid, String title, String subtitle) {
        Circle circle = new Circle(23.0);
        circle.setFill(Color.web(paid ? "#E7F6EC" : "#E8F0FB"));

        SVGPath icon = new SVGPath();
        icon.setContent(paid
                ? "M5 13l4 4L19 7"
                : "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6 M8 13h8 M8 17h6");
        icon.setFill(Color.TRANSPARENT);
        icon.setStroke(Color.web(paid ? "#1B8A4B" : "#164282"));
        icon.setStrokeWidth(paid ? 2.6 : 1.8);
        icon.setStrokeLineCap(StrokeLineCap.ROUND);
        icon.setStrokeLineJoin(StrokeLineJoin.ROUND);
        icon.setScaleX(1.1);
        icon.setScaleY(1.1);

        StackPane badge = new StackPane(circle, icon);

        Label lblTitle = new Label(title);
        lblTitle.setStyle("-fx-font-size: 19px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
        Label lblSubtitle = new Label(subtitle);
        lblSubtitle.setWrapText(true);
        lblSubtitle.setStyle("-fx-font-size: 12.5px; -fx-text-fill: " + INK_MUTED + ";");

        VBox texts = new VBox(2.0, lblTitle, lblSubtitle);
        HBox header = new HBox(14.0, badge, texts);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(22.0, 22.0, 16.0, 22.0));
        return header;
    }

    private static VBox buildTicketCard(String meta, List<Line> lines, CartTotals totals) {
        Label lblMeta = new Label(meta);
        lblMeta.setWrapText(true);
        lblMeta.setStyle("-fx-font-size: 11.5px; -fx-text-fill: " + INK_MUTED + ";");

        javafx.scene.Node detail = buildLinesGrid(lines);
        if (lines.size() > MAX_LINES_WITHOUT_SCROLL) {
            ScrollPane scroll = new ScrollPane(detail);
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroll.setPrefViewportHeight(230.0);
            scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
            detail = scroll;
        }

        VBox card = new VBox(12.0, lblMeta, divider(), detail, divider(), buildTotals(totals));
        card.setPadding(new Insets(16.0));
        card.setStyle("-fx-background-color: #F4F7FB; -fx-background-radius: 12px;"
                + " -fx-border-color: " + BORDER + "; -fx-border-radius: 12px; -fx-border-width: 1px;");
        return card;
    }

    private static GridPane buildLinesGrid(List<Line> lines) {
        GridPane grid = new GridPane();
        grid.setHgap(10.0);
        grid.setVgap(9.0);

        ColumnConstraints qty = new ColumnConstraints(42.0);
        ColumnConstraints name = new ColumnConstraints();
        name.setHgrow(Priority.ALWAYS);
        name.setFillWidth(true);
        ColumnConstraints unit = new ColumnConstraints(74.0);
        unit.setHalignment(javafx.geometry.HPos.RIGHT);
        ColumnConstraints total = new ColumnConstraints(84.0);
        total.setHalignment(javafx.geometry.HPos.RIGHT);
        grid.getColumnConstraints().addAll(qty, name, unit, total);

        String headStyle = "-fx-font-size: 10.5px; -fx-font-weight: 700; -fx-text-fill: " + INK_MUTED + ";";
        grid.add(styled("CANT.", headStyle), 0, 0);
        grid.add(styled("ARTÍCULO", headStyle), 1, 0);
        grid.add(styled("P. UNIT.", headStyle), 2, 0);
        grid.add(styled("IMPORTE", headStyle), 3, 0);

        int row = 1;
        for (Line line : lines) {
            Label lblQty = styled(line.quantity() + "×", "-fx-font-size: 13px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
            Label lblName = styled(line.name(), "-fx-font-size: 13px; -fx-text-fill: " + INK + ";");
            lblName.setWrapText(true);
            lblName.setMaxWidth(Double.MAX_VALUE);
            lblName.setMinHeight(Region.USE_PREF_SIZE);
            Label lblUnit = styled(ReceiptFormatter.formatCurrency(line.unitPrice()),
                    "-fx-font-size: 12.5px; -fx-text-fill: #35527A;");
            Label lblTotal = styled(ReceiptFormatter.formatCurrency(line.lineTotal()),
                    "-fx-font-size: 13px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");

            grid.add(lblQty, 0, row);
            grid.add(lblName, 1, row);
            grid.add(lblUnit, 2, row);
            grid.add(lblTotal, 3, row);
            row++;
        }
        return grid;
    }

    private static VBox buildTotals(CartTotals totals) {
        VBox box = new VBox(6.0);
        box.getChildren().add(totalRow("Subtotal", ReceiptFormatter.formatCurrency(totals.subtotal()), false, null));

        boolean hasDiscount = totals.discount().signum() > 0;
        box.getChildren().add(totalRow("Descuento",
                hasDiscount ? "−" + ReceiptFormatter.formatCurrency(totals.discount())
                        : ReceiptFormatter.formatCurrency(BigDecimal.ZERO),
                false, hasDiscount ? "#E65A28" : null));
        box.getChildren().add(totalRow("IVA (16%)", ReceiptFormatter.formatCurrency(totals.tax()), false, null));

        Region gap = new Region();
        gap.setMinHeight(4.0);
        box.getChildren().addAll(gap, totalRow("TOTAL", ReceiptFormatter.formatCurrency(totals.total()), true, null));
        return box;
    }

    private static HBox totalRow(String label, String value, boolean emphasis, String valueColor) {
        Label lblLabel = new Label(label);
        Label lblValue = new Label(value);
        if (emphasis) {
            lblLabel.setStyle("-fx-font-size: 15px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
            lblValue.setStyle("-fx-font-size: 24px; -fx-font-weight: 800; -fx-text-fill: " + INK + ";");
        } else {
            lblLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #35527A;");
            lblValue.setStyle("-fx-font-size: 13px; -fx-font-weight: 600; -fx-text-fill: "
                    + (valueColor != null ? valueColor : INK) + ";");
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(lblLabel, spacer, lblValue);
        row.setAlignment(Pos.BASELINE_LEFT);
        return row;
    }

    private static HBox buildFooter(Stage stage, Button btnOk, int units, int lineCount, String plainText) {
        Label lblSummary = new Label(units + (units == 1 ? " artículo" : " artículos")
                + " · " + lineCount + (lineCount == 1 ? " partida" : " partidas"));
        lblSummary.setStyle("-fx-font-size: 12px; -fx-text-fill: " + INK_MUTED + ";");

        Button btnCopy = new Button("Copiar ticket");
        btnCopy.setStyle("-fx-background-color: #164282; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 9px 20px; -fx-cursor: hand;");
        btnCopy.setFocusTraversable(false);
        btnCopy.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(plainText != null ? plainText : "");
            Clipboard.getSystemClipboard().setContent(content);
            btnCopy.setText("¡Copiado!");
        });

        btnOk.setDefaultButton(true);
        btnOk.setStyle("-fx-background-color: #D83244; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 9px 28px; -fx-cursor: hand;");
        btnOk.setOnAction(e -> stage.close());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10.0, lblSummary, spacer, btnCopy, btnOk);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(16.0, 22.0, 20.0, 22.0));
        return footer;
    }

    private static Region divider() {
        Region line = new Region();
        line.setMinHeight(1.0);
        line.setPrefHeight(1.0);
        line.setMaxHeight(1.0);
        line.setStyle("-fx-background-color: " + BORDER + ";");
        return line;
    }

    private static Label styled(String text, String style) {
        Label label = new Label(text);
        label.setStyle(style);
        return label;
    }

    private static String safe(String text) {
        return text != null && !text.isBlank() ? text : "Caja 01";
    }
}