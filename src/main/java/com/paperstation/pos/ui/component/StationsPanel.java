package com.paperstation.pos.ui.component;

import com.paperstation.pos.model.Station;
import com.paperstation.pos.model.StationSession;
import com.paperstation.pos.service.ReceiptFormatter;
import com.paperstation.pos.service.StationCharge;
import com.paperstation.pos.service.StationService;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Pestaña «Equipos»: tablero de computadoras del cibercafé. Permite asignar un cliente a un equipo
 * libre, ver el tiempo y el importe acumulado en vivo y, al terminar, enviar el cobro por tiempo al
 * ticket actual.
 *
 * <p>El cobro se delega en el callback {@code onCharge}: devuelve {@code true} si el importe se
 * agregó al ticket; solo entonces se libera el equipo, de modo que un cobro nunca se pierde.</p>
 */
public class StationsPanel extends VBox {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String INK = "#0C2340";
    private static final String INK_MUTED = "#6882A6";
    private static final String BORDER = "#D6E2F0";

    /** Número de equipos por fila. */
    private static final int COLUMNS = 3;

    private enum Mode { NORMAL, CONFIRM_CHARGE, CONFIRM_RELEASE }

    private final StationService service;
    private final Predicate<StationCharge> onCharge;

    private final Label lblSummary = new Label();
    private final GridPane grid = new GridPane();
    private final List<StationCard> cards = new ArrayList<>();
    private final Timeline ticker;

    /**
     * @param service  servicio de equipos
     * @param onCharge agrega el cobro al ticket; devuelve {@code true} si lo logró
     */
    public StationsPanel(StationService service, Predicate<StationCharge> onCharge) {
        this.service = service;
        this.onCharge = onCharge;

        setSpacing(14.0);
        setPadding(new Insets(20.0));
        setStyle("-fx-background-color: white; -fx-background-radius: 14px;");

        Label title = new Label("Equipos de cómputo");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
        Label subtitle = new Label("Tarifa: " + ReceiptFormatter.formatCurrency(StationService.HOURLY_RATE)
                + " por hora · se cobra por bloques de " + StationService.BLOCK_MINUTES
                + " min (mínimo " + StationService.MINIMUM_BLOCKS + " bloque) + IVA");
        subtitle.setWrapText(true);
        subtitle.setStyle("-fx-font-size: 12px; -fx-text-fill: " + INK_MUTED + ";");
        lblSummary.setStyle("-fx-font-size: 13px; -fx-font-weight: 600; -fx-text-fill: #164282;");

        // Cuadrícula de 3 columnas iguales: las tarjetas se estiran para llenar todo el ancho
        grid.setHgap(14.0);
        grid.setVgap(14.0);
        grid.setPadding(new Insets(4.0));
        for (int i = 0; i < COLUMNS; i++) {
            ColumnConstraints col = new ColumnConstraints();
            col.setPercentWidth(100.0 / COLUMNS);
            col.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(col);
        }

        int index = 0;
        for (Station station : service.getStations()) {
            StationCard card = new StationCard(station);
            cards.add(card);
            grid.add(card, index % COLUMNS, index / COLUMNS);
            index++;
        }

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        getChildren().addAll(new VBox(3.0, title, subtitle, lblSummary), scroll);
        updateSummary();

        ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> cards.forEach(StationCard::tick)));
        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.play();
    }

    /** Detiene el cronómetro al cerrar la aplicación. */
    public void dispose() {
        ticker.stop();
    }

    private void updateSummary() {
        long busy = service.occupiedCount();
        int total = service.getStations().size();
        lblSummary.setText(busy + " de " + total + (total == 1 ? " equipo ocupado" : " equipos ocupados"));
    }

    // ------------------------------------------------------------------ tarjeta de equipo

    private final class StationCard extends VBox {

        private final Station station;
        private Mode mode = Mode.NORMAL;
        private Label lblElapsed = new Label();
        private Label lblCost = new Label();

        StationCard(Station station) {
            this.station = station;
            setSpacing(9.0);
            setPadding(new Insets(14.0));
            // Sin ancho fijo: la tarjeta se ajusta a su columna y a la altura de su fila
            setMaxWidth(Double.MAX_VALUE);
            setMaxHeight(Double.MAX_VALUE);
            station.sessionProperty().addListener((obs, oldSession, newSession) -> {
                mode = Mode.NORMAL;
                render();
                updateSummary();
            });
            render();
        }

        private void render() {
            getChildren().clear();
            StationSession session = station.getSession();
            boolean occupied = session != null;

            setStyle("-fx-background-color: #F4F7FB; -fx-background-radius: 12px; -fx-border-radius: 12px;"
                    + (occupied ? " -fx-border-color: #E65A28; -fx-border-width: 1.5px;"
                    : " -fx-border-color: " + BORDER + "; -fx-border-width: 1px;"));

            Label lblName = new Label(station.getName());
            lblName.setStyle("-fx-font-size: 16px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
            Label chip = new Label(occupied ? "Ocupado" : "Libre");
            chip.setStyle("-fx-font-size: 11px; -fx-font-weight: 700; -fx-background-radius: 10px;"
                    + " -fx-padding: 2px 9px; "
                    + (occupied ? "-fx-background-color: #FFF1E8; -fx-text-fill: #B23E14;"
                    : "-fx-background-color: #E7F6EC; -fx-text-fill: #1B8A4B;"));
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox head = new HBox(8.0, lblName, spacer, chip);
            head.setAlignment(Pos.CENTER_LEFT);
            getChildren().add(head);

            if (occupied) {
                renderOccupied(session);
            } else {
                renderFree();
            }
        }

        private void renderFree() {
            Label lblFree = new Label("Disponible para un cliente");
            lblFree.setStyle("-fx-font-size: 12px; -fx-text-fill: " + INK_MUTED + ";");

            TextField txtClient = new TextField();
            txtClient.setPromptText("Nombre del cliente (opcional)");

            Button btnAssign = new Button("Asignar equipo");
            btnAssign.setMaxWidth(Double.MAX_VALUE);
            btnAssign.setStyle("-fx-background-color: #164282; -fx-text-fill: white; -fx-font-weight: 700;"
                    + " -fx-background-radius: 8px; -fx-padding: 8px 16px; -fx-cursor: hand;");
            Runnable assign = () -> service.assign(station, txtClient.getText());
            btnAssign.setOnAction(e -> assign.run());
            txtClient.setOnAction(e -> assign.run());

            getChildren().addAll(lblFree, txtClient, btnAssign);
        }

        private void renderOccupied(StationSession session) {
            Label lblClient = new Label(session.clientName());
            lblClient.setWrapText(true);
            lblClient.setStyle("-fx-font-size: 13.5px; -fx-font-weight: 700; -fx-text-fill: " + INK + ";");
            Label lblStart = new Label("Inicio: " + session.startedAt().format(TIME_FORMAT));
            lblStart.setStyle("-fx-font-size: 11.5px; -fx-text-fill: " + INK_MUTED + ";");

            lblElapsed = new Label("00:00:00");
            lblElapsed.setStyle("-fx-font-size: 25px; -fx-font-weight: 800; -fx-text-fill: " + INK + ";");
            lblCost = new Label();
            lblCost.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 700; -fx-text-fill: #B23E14;");

            getChildren().addAll(lblClient, lblStart, lblElapsed, lblCost, buildActions());
            tick();
        }

        private HBox buildActions() {
            HBox actions = new HBox(8.0);
            actions.setAlignment(Pos.CENTER_LEFT);

            if (mode == Mode.NORMAL) {
                Button btnRelease = new Button("Liberar");
                btnRelease.setStyle("-fx-background-color: white; -fx-text-fill: #B23E14; -fx-font-weight: 700;"
                        + " -fx-background-radius: 8px; -fx-border-color: #E65A28; -fx-border-radius: 8px;"
                        + " -fx-padding: 7px 12px; -fx-cursor: hand;");
                btnRelease.setOnAction(e -> switchMode(Mode.CONFIRM_RELEASE));

                Button btnFinish = new Button("Finalizar y cobrar");
                btnFinish.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(btnFinish, Priority.ALWAYS);
                btnFinish.setStyle("-fx-background-color: #D83244; -fx-text-fill: white; -fx-font-weight: 700;"
                        + " -fx-background-radius: 8px; -fx-padding: 8px 12px; -fx-cursor: hand;");
                btnFinish.setOnAction(e -> switchMode(Mode.CONFIRM_CHARGE));
                actions.getChildren().addAll(btnRelease, btnFinish);
                return actions;
            }

            boolean charging = mode == Mode.CONFIRM_CHARGE;
            VBox box = new VBox(6.0);
            Label ask = new Label(charging
                    ? "¿Finalizar y enviar el cobro al ticket?"
                    : "¿Liberar sin cobrar este tiempo?");
            ask.setWrapText(true);
            ask.setStyle("-fx-font-size: 12px; -fx-font-weight: 700; -fx-text-fill: #B23E14;");

            Button btnNo = new Button("No");
            btnNo.setStyle("-fx-background-color: #164282; -fx-text-fill: white; -fx-font-weight: 700;"
                    + " -fx-background-radius: 8px; -fx-padding: 7px 18px; -fx-cursor: hand;");
            btnNo.setOnAction(e -> switchMode(Mode.NORMAL));

            Button btnYes = new Button(charging ? "Sí, cobrar" : "Sí, liberar");
            btnYes.setStyle("-fx-background-color: #E65A28; -fx-text-fill: white; -fx-font-weight: 700;"
                    + " -fx-background-radius: 8px; -fx-padding: 7px 18px; -fx-cursor: hand;");
            btnYes.setOnAction(e -> confirm(charging));

            HBox buttons = new HBox(8.0, btnNo, btnYes);
            box.getChildren().addAll(ask, buttons);
            actions.getChildren().add(box);
            return actions;
        }

        private void switchMode(Mode newMode) {
            mode = newMode;
            render();
        }

        private void confirm(boolean charge) {
            if (!station.isOccupied()) {
                return;
            }
            if (charge) {
                StationCharge result = service.currentCharge(station);
                if (onCharge.test(result)) {
                    service.release(station);
                } else {
                    switchMode(Mode.NORMAL); // el cobro no se pudo agregar: el equipo sigue ocupado
                }
            } else {
                service.release(station);
            }
        }

        /** Actualiza cronómetro e importe en vivo. */
        void tick() {
            if (!station.isOccupied()) {
                return;
            }
            StationCharge charge = service.currentCharge(station);
            lblElapsed.setText(StationService.formatClock(charge.elapsed()));
            lblCost.setText(ReceiptFormatter.formatCurrency(charge.amount()) + " · " + charge.blocks()
                    + (charge.blocks() == 1 ? " bloque" : " bloques"));
        }
    }
}