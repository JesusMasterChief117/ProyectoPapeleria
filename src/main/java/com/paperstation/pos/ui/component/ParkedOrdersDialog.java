package com.paperstation.pos.ui.component;

import com.paperstation.pos.model.OrderItem;
import com.paperstation.pos.service.CartService;
import com.paperstation.pos.service.ParkedOrder;
import com.paperstation.pos.service.ReceiptFormatter;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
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

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/**
 * Ventana «Ventas en espera»: lista las cuentas guardadas temporalmente y permite recuperar una
 * (pasa al carrito activo con su descuento) o eliminarla (con confirmación en la propia fila).
 *
 * <p>Es autocontenida: los estilos van en línea y reutiliza las hojas de estilo de la ventana
 * propietaria para heredar la tipografía de la aplicación.</p>
 */
public final class ParkedOrdersDialog {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String INK = "#0C2340";
    private static final String INK_MUTED = "#6882A6";
    private static final String BORDER = "#D6E2F0";
    private static final double ROW_HEIGHT_ESTIMATE = 142.0;

    private final CartService cartService;
    private final Consumer<String> statusConsumer;
    private final Stage stage = new Stage();
    private final VBox listBox = new VBox(10.0);
    private final Label lblSubtitle = new Label();
    private final ScrollPane scroll = new ScrollPane(listBox);

    private ParkedOrdersDialog(CartService cartService, Consumer<String> statusConsumer) {
        this.cartService = cartService;
        this.statusConsumer = statusConsumer != null ? statusConsumer : msg -> {};
    }

    /** Muestra la ventana y bloquea hasta que se cierre. */
    public static void show(Window owner, CartService cartService, Consumer<String> statusConsumer) {
        if (cartService == null) return;
        new ParkedOrdersDialog(cartService, statusConsumer).open(owner);
    }

    // ------------------------------------------------------------------ construcción

    private void open(Window owner) {
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }
        stage.setTitle("Ventas en espera");
        stage.setResizable(false);

        listBox.setPadding(new Insets(2.0, 4.0, 4.0, 2.0));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");

        Button btnClose = new Button("Cerrar");
        btnClose.setStyle("-fx-background-color: #164282; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 9px 28px; -fx-cursor: hand;");
        btnClose.setDefaultButton(true);
        btnClose.setOnAction(e -> stage.close());

        HBox footer = new HBox(btnClose);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.setPadding(new Insets(14.0, 22.0, 20.0, 22.0));

        VBox body = new VBox(scroll);
        body.setPadding(new Insets(0.0, 22.0, 0.0, 22.0));

        VBox root = new VBox(0.0, buildHeader(), body, footer);
        root.setPrefWidth(520.0);
        root.setStyle("-fx-background-color: white;");

        Scene scene = new Scene(root);
        if (owner != null && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                stage.close();
            }
        });

        rebuildList();
        stage.setScene(scene);
        stage.showAndWait();
    }

    private HBox buildHeader() {
        Circle circle = new Circle(23.0);
        circle.setFill(Color.web("#FFF1E8"));

        SVGPath icon = new SVGPath();
        icon.setContent("M8 5v14 M16 5v14");
        icon.setFill(Color.TRANSPARENT);
        icon.setStroke(Color.web("#E65A28"));
        icon.setStrokeWidth(2.8);
        icon.setStrokeLineCap(StrokeLineCap.ROUND);
        icon.setStrokeLineJoin(StrokeLineJoin.ROUND);

        Label lblTitle = new Label("Ventas en espera");
        lblTitle.setStyle("-fx-font-size: 19px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
        lblSubtitle.setWrapText(true);
        lblSubtitle.setStyle("-fx-font-size: 12.5px; -fx-text-fill: " + INK_MUTED + ";");

        HBox header = new HBox(14.0, new StackPane(circle, icon), new VBox(2.0, lblTitle, lblSubtitle));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(22.0, 22.0, 16.0, 22.0));
        return header;
    }

    // ------------------------------------------------------------------ lista

    private void rebuildList() {
        List<ParkedOrder> parked = cartService.getParkedOrders();
        int n = parked.size();
        lblSubtitle.setText(n == 0
                ? "No hay ventas en espera."
                : n + (n == 1 ? " cuenta guardada" : " cuentas guardadas")
                + " · Recupera una o elimínala si el cliente ya no regresó.");

        listBox.getChildren().clear();
        if (!cartService.isEmpty() && n > 0) {
            Label hint = new Label("Hay una venta en curso: cóbrala o ponla en espera para poder recuperar otra.");
            hint.setWrapText(true);
            hint.setStyle("-fx-font-size: 12px; -fx-font-weight: 600; -fx-text-fill: #B23E14;");
            listBox.getChildren().add(hint);
        }
        for (ParkedOrder order : parked) {
            listBox.getChildren().add(buildRow(order));
        }
        scroll.setPrefViewportHeight(Math.min(400.0, Math.max(ROW_HEIGHT_ESTIMATE, ROW_HEIGHT_ESTIMATE * n)));
    }

    private VBox buildRow(ParkedOrder order) {
        Label lblName = new Label(order.label());
        lblName.setStyle("-fx-font-size: 14.5px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
        Label lblTime = new Label("Guardada a las " + order.parkedAt().format(TIME_FORMAT));
        lblTime.setStyle("-fx-font-size: 11.5px; -fx-text-fill: " + INK_MUTED + ";");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox top = new HBox(8.0, lblName, spacer, lblTime);
        top.setAlignment(Pos.CENTER_LEFT);

        Label lblPreview = new Label(buildPreview(order));
        lblPreview.setWrapText(true);
        lblPreview.setMinHeight(Region.USE_PREF_SIZE);
        lblPreview.setStyle("-fx-font-size: 12px; -fx-text-fill: #35527A;");

        int units = order.totalUnits();
        Label lblUnits = new Label(units + (units == 1 ? " artículo" : " artículos"));
        lblUnits.setStyle("-fx-font-size: 12px; -fx-text-fill: " + INK_MUTED + ";");
        Label lblTotal = new Label(ReceiptFormatter.formatCurrency(order.totals().total()));
        lblTotal.setStyle("-fx-font-size: 17px; -fx-font-weight: 800; -fx-text-fill: " + INK + ";");
        VBox amounts = new VBox(0.0, lblUnits, lblTotal);

        HBox actions = new HBox(8.0);
        actions.setAlignment(Pos.CENTER_RIGHT);
        showNormalActions(actions, order);

        Region spacer2 = new Region();
        HBox.setHgrow(spacer2, Priority.ALWAYS);
        HBox bottom = new HBox(10.0, amounts, spacer2, actions);
        bottom.setAlignment(Pos.CENTER_LEFT);

        VBox row = new VBox(8.0, top, lblPreview, bottom);
        row.setPadding(new Insets(14.0));
        row.setStyle("-fx-background-color: #F4F7FB; -fx-background-radius: 12px;"
                + " -fx-border-color: " + BORDER + "; -fx-border-radius: 12px; -fx-border-width: 1px;");
        return row;
    }

    private void showNormalActions(HBox actions, ParkedOrder order) {
        Button btnDelete = new Button("Eliminar");
        btnDelete.setStyle("-fx-background-color: white; -fx-text-fill: #B23E14; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-border-color: #E65A28; -fx-border-radius: 8px;"
                + " -fx-padding: 7px 16px; -fx-cursor: hand;");
        btnDelete.setOnAction(e -> showConfirmActions(actions, order));

        Button btnRestore = new Button("Recuperar");
        btnRestore.setStyle("-fx-background-color: #D83244; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 8px 20px; -fx-cursor: hand;");
        btnRestore.setDisable(!cartService.isEmpty());
        btnRestore.setOnAction(e -> {
            if (cartService.restoreParkedOrder(order)) {
                statusConsumer.accept(order.label() + " recuperada con su descuento.");
                stage.close();
            } else {
                statusConsumer.accept("No se pudo recuperar " + order.label() + ": hay una venta en curso.");
                rebuildList();
            }
        });

        actions.getChildren().setAll(btnDelete, btnRestore);
    }

    private void showConfirmActions(HBox actions, ParkedOrder order) {
        Label ask = new Label("¿Eliminar esta cuenta?");
        ask.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 700; -fx-text-fill: #B23E14;");

        Button btnKeep = new Button("No, conservar");
        btnKeep.setStyle("-fx-background-color: #164282; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 7px 14px; -fx-cursor: hand;");
        btnKeep.setOnAction(e -> showNormalActions(actions, order));

        Button btnConfirm = new Button("Sí, eliminar");
        btnConfirm.setStyle("-fx-background-color: #E65A28; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 7px 14px; -fx-cursor: hand;");
        btnConfirm.setOnAction(e -> {
            cartService.discardParkedOrder(order);
            statusConsumer.accept(order.label() + " eliminada.");
            if (cartService.getParkedOrders().isEmpty()) {
                stage.close();
            } else {
                rebuildList();
            }
        });

        actions.getChildren().setAll(ask, btnKeep, btnConfirm);
    }

    /** Resumen corto de lo guardado: «2× Cuaderno…, 1× Bolígrafo… y 3 más». */
    private static String buildPreview(ParkedOrder order) {
        List<OrderItem> items = order.items();
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(3, items.size());
        for (int i = 0; i < shown; i++) {
            OrderItem item = items.get(i);
            if (i > 0) sb.append(", ");
            sb.append(item.quantity()).append("× ").append(shorten(item.product().name(), 28));
        }
        if (items.size() > shown) {
            sb.append(" y ").append(items.size() - shown).append(" más");
        }
        return sb.toString();
    }

    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1).trim() + "…";
    }
}