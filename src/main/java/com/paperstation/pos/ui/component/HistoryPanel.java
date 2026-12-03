package com.paperstation.pos.ui.component;

import com.paperstation.pos.model.Order;
import com.paperstation.pos.service.ReceiptFormatter;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/**
 * Pestaña «Historial»: lista las ventas cobradas en la sesión actual (la más reciente primero)
 * y muestra el ticket de la venta seleccionada.
 *
 * <p>Se enlaza a la lista observable de {@code CartService#getOrderHistory()}, por lo que cada
 * cobro aparece automáticamente sin necesidad de refrescar.</p>
 */
public class HistoryPanel extends VBox {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm", Locale.of("es", "MX"));

    private final ObservableList<Order> orders;
    private final String registerId;
    private final ReceiptFormatter receiptFormatter = new ReceiptFormatter();

    private final TableView<Order> table = new TableView<>();
    private final TextArea receiptArea = new TextArea();
    private final Label lblSummary = new Label();

    public HistoryPanel(ObservableList<Order> orders, String registerId) {
        this.orders = Objects.requireNonNull(orders, "orders");
        this.registerId = registerId != null ? registerId : "Caja 01";

        setSpacing(14.0);
        setPadding(new Insets(20.0));
        setStyle("-fx-background-color: white; -fx-background-radius: 14px;");

        getChildren().addAll(buildHeader(), buildContent());

        orders.addListener((ListChangeListener<Order>) change -> updateSummary());
        updateSummary();
    }

    private VBox buildHeader() {
        Label title = new Label("Historial de ventas");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: 700; -fx-text-fill: #0C2340;");

        Label subtitle = new Label("Ventas cobradas en esta sesión. Selecciona una para ver su ticket.");
        subtitle.setStyle("-fx-font-size: 12px; -fx-text-fill: #6882A6;");

        lblSummary.setStyle("-fx-font-size: 13px; -fx-font-weight: 600; -fx-text-fill: #164282;");

        VBox header = new VBox(3.0, title, subtitle, lblSummary);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    private HBox buildContent() {
        configureTable();
        configureReceiptArea();

        HBox content = new HBox(16.0, table, receiptArea);
        HBox.setHgrow(table, Priority.ALWAYS);
        VBox.setVgrow(content, Priority.ALWAYS);
        return content;
    }

    private void configureTable() {
        TableColumn<Order, String> colId = new TableColumn<>("Folio");
        colId.setCellValueFactory(cd -> new ReadOnlyStringWrapper(cd.getValue().orderId()));
        colId.setPrefWidth(110);

        TableColumn<Order, String> colDate = new TableColumn<>("Fecha");
        colDate.setCellValueFactory(cd -> new ReadOnlyStringWrapper(cd.getValue().date().format(DATE_FORMAT)));
        colDate.setPrefWidth(150);

        TableColumn<Order, String> colCashier = new TableColumn<>("Cajero");
        colCashier.setCellValueFactory(cd -> new ReadOnlyStringWrapper(cd.getValue().cashierName()));
        colCashier.setPrefWidth(90);

        TableColumn<Order, Number> colUnits = new TableColumn<>("Artículos");
        colUnits.setCellValueFactory(cd -> new ReadOnlyIntegerWrapper(cd.getValue().totalUnits()));
        colUnits.setPrefWidth(80);
        colUnits.setStyle("-fx-alignment: CENTER;");

        TableColumn<Order, BigDecimal> colTotal = new TableColumn<>("Total");
        colTotal.setCellValueFactory(cd -> new ReadOnlyObjectWrapper<>(cd.getValue().total()));
        colTotal.setPrefWidth(100);
        colTotal.setStyle("-fx-alignment: CENTER_RIGHT;");
        colTotal.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(BigDecimal amount, boolean empty) {
                super.updateItem(amount, empty);
                setText(empty || amount == null ? null : ReceiptFormatter.formatCurrency(amount));
            }
        });

        table.getColumns().addAll(colId, colDate, colCashier, colUnits, colTotal);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setItems(orders);
        table.setPlaceholder(new Label("Aún no hay ventas registradas en esta sesión."));
        table.setFocusTraversable(false);

        table.getSelectionModel().selectedItemProperty().addListener((obs, oldOrder, newOrder) -> {
            receiptArea.setText(newOrder == null ? "" : receiptFormatter.formatOrderReceipt(registerId, newOrder));
        });
    }

    private void configureReceiptArea() {
        receiptArea.setEditable(false);
        receiptArea.setWrapText(false);
        receiptArea.setFocusTraversable(false);
        receiptArea.setPromptText("Selecciona una venta para ver su ticket.");
        receiptArea.setPrefWidth(360);
        receiptArea.setMinWidth(360);
        receiptArea.setMaxWidth(360);
        receiptArea.setStyle("-fx-font-family: 'Consolas', 'Courier New', monospace; -fx-font-size: 12px;");
    }

    private void updateSummary() {
        BigDecimal sold = orders.stream()
                .map(Order::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int count = orders.size();
        lblSummary.setText(count + (count == 1 ? " venta" : " ventas")
                + " · Total vendido: " + ReceiptFormatter.formatCurrency(sold));
    }
}