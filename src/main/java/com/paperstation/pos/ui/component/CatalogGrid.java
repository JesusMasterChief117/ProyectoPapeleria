package com.paperstation.pos.ui.component;

import com.paperstation.pos.model.Product;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Grilla responsiva de productos ({@code CatalogGrid}) para la sección central/derecha del POS.
 *
 * <p>Extiende {@link ScrollPane} e integra un {@link GridPane} con columnas de igual ancho cuyo
 * número se recalcula según el viewport disponible. A diferencia de una grilla de celdas de alto
 * fijo, cada fila toma la altura que necesita el texto de sus {@link ProductCardNode}, de modo que
 * las tarjetas se ajustan a su contenido sin recortar nombres ni descripciones.</p>
 */
public class CatalogGrid extends ScrollPane {

    // ===== ESPACIO entre tarjetas =====
    private static final double HGAP = 24.0;   // Espacio horizontal (entre columnas)
    private static final double VGAP = 24.0;   // Espacio vertical (entre filas)

    // ===== TAMAÑO: ancho mínimo de cada tarjeta (define cuántas columnas caben) =====
    private static final double MIN_TILE_WIDTH = 240.0;

    // Espacio alrededor de toda la cuadrícula (arriba, derecha, abajo, izquierda)
    private static final Insets GRID_PADDING = new Insets(12.0, 16.0, 28.0, 12.0);

    private final GridPane grid = new GridPane();
    private final VBox emptyStatePane;
    private final Map<String, ProductCardNode> cardCache = new HashMap<>();

    private List<ProductCardNode> visibleCards = List.of();
    private int columns = 3;

    public CatalogGrid() {
        getStyleClass().add("catalog-grid-scroll");
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        setPannable(false);

        grid.getStyleClass().add("catalog-tile-pane");
        grid.setHgap(HGAP);
        grid.setVgap(VGAP);
        grid.setPadding(GRID_PADDING);
        grid.setAlignment(Pos.TOP_LEFT);
        grid.setMaxWidth(Double.MAX_VALUE);

        emptyStatePane = buildEmptySearchState();

        setContent(grid);

        // Responsividad: recalcula el número de columnas según el ancho real del viewport
        viewportBoundsProperty().addListener((obs, oldBounds, newBounds) -> {
            if (newBounds != null && newBounds.getWidth() > 0) {
                updateResponsiveColumns(newBounds.getWidth());
            }
        });
    }

    /**
     * Pobla la grilla con instancias de {@link ProductCardNode}.
     *
     * @param products       lista de productos filtrados a mostrar
     * @param onProductAdded callback invocado al pulsar una tarjeta
     */
    public void setProducts(List<Product> products, Consumer<Product> onProductAdded) {
        if (products == null || products.isEmpty()) {
            visibleCards = List.of();
            grid.getChildren().clear();
            setFitToHeight(true);
            setContent(emptyStatePane);
            return;
        }

        setFitToHeight(false);
        if (getContent() != grid) {
            setContent(grid);
        }

        List<ProductCardNode> cards = new ArrayList<>(products.size());
        for (Product product : products) {
            ProductCardNode cardNode = cardCache.computeIfAbsent(
                    product.id(),
                    id -> new ProductCardNode(product, onProductAdded)
            );
            cardNode.setOnAdd(onProductAdded);
            cards.add(cardNode);
        }
        visibleCards = cards;

        if (getViewportBounds() != null && getViewportBounds().getWidth() > 0) {
            columns = computeColumns(getViewportBounds().getWidth());
        }
        layoutCards();
    }

    private int computeColumns(double viewportWidth) {
        double horizontalInsets = GRID_PADDING.getLeft() + GRID_PADDING.getRight();
        double usableWidth = Math.max(MIN_TILE_WIDTH, viewportWidth - horizontalInsets - 4.0);
        return Math.max(1, (int) Math.floor((usableWidth + HGAP) / (MIN_TILE_WIDTH + HGAP)));
    }

    private void updateResponsiveColumns(double viewportWidth) {
        int newColumns = computeColumns(viewportWidth);
        if (newColumns != columns) {
            columns = newColumns;
            layoutCards();
        }
    }

    /** Reparte las tarjetas visibles en {@code columns} columnas iguales; el alto de cada fila lo da el texto. */
    private void layoutCards() {
        grid.getChildren().clear();
        grid.getColumnConstraints().clear();

        for (int c = 0; c < columns; c++) {
            ColumnConstraints constraints = new ColumnConstraints();
            constraints.setPercentWidth(100.0 / columns);
            constraints.setHgrow(Priority.ALWAYS);
            constraints.setFillWidth(true);
            grid.getColumnConstraints().add(constraints);
        }

        for (int i = 0; i < visibleCards.size(); i++) {
            ProductCardNode card = visibleCards.get(i);
            GridPane.setFillWidth(card, true);
            GridPane.setFillHeight(card, true);
            grid.add(card, i % columns, i / columns);
        }
    }

    private VBox buildEmptySearchState() {
        VBox box = new VBox(10.0);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(64.0, 24.0, 64.0, 24.0));
        box.getStyleClass().add("catalog-empty-state");

        SVGPath searchIcon = new SVGPath();
        searchIcon.setContent("M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z M21 21l-4.35-4.35");
        searchIcon.setFill(Color.TRANSPARENT);
        searchIcon.setStroke(Color.web("#94A3B8"));
        searchIcon.setStrokeWidth(1.9);
        searchIcon.setStrokeLineCap(StrokeLineCap.ROUND);
        searchIcon.setStrokeLineJoin(StrokeLineJoin.ROUND);
        searchIcon.setScaleX(1.25);
        searchIcon.setScaleY(1.25);

        StackPane iconCircle = new StackPane(searchIcon);
        iconCircle.setPrefSize(52.0, 52.0);
        iconCircle.setMaxSize(52.0, 52.0);
        iconCircle.getStyleClass().add("catalog-empty-icon");

        Label lblTitle = new Label("Sin coincidencias en esta sección");
        lblTitle.getStyleClass().add("catalog-empty-title");

        Label lblSub = new Label("Prueba con otro término de búsqueda o cambia de pestaña en el navegador superior.");
        lblSub.getStyleClass().add("catalog-empty-subtitle");
        lblSub.setWrapText(true);

        box.getChildren().addAll(iconCircle, lblTitle, lblSub);
        return box;
    }

    public GridPane getGridPane() {
        return grid;
    }
}