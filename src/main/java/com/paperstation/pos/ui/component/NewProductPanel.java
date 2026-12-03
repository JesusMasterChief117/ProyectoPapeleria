package com.paperstation.pos.ui.component;

import com.paperstation.pos.model.Category;
import com.paperstation.pos.model.Product;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Pestaña «Nuevo producto»: formulario para dar de alta artículos en el catálogo.
 *
 * <p>El panel valida los campos y construye el {@link Product}; el alta real se delega en el
 * callback {@code onSave}, que puede lanzar {@link IllegalArgumentException} (por ejemplo, código
 * duplicado) y cuyo mensaje se muestra en el formulario.</p>
 */
public class NewProductPanel extends ScrollPane {

    /** Categorías asignables al crear un producto (TODOS es solo un filtro). */
    private static final List<Category> ASSIGNABLE_CATEGORIES = List.of(
            Category.PAPELERIA,
            Category.ESCOLAR,
            Category.ESCRITURA,
            Category.ARTE,
            Category.OFICINA,
            Category.CIBERCAFE,
            Category.COPIAS_E_IMPRESIONES
    );

    /** Iconos que sabe dibujar {@code ProductCardNode}: nombre lógico → etiqueta visible. */
    private static final Map<String, String> ICONS = new LinkedHashMap<>();
    static {
        ICONS.put("notebook", "Cuaderno");
        ICONS.put("pen", "Bolígrafo / Plumón");
        ICONS.put("glue", "Pegamento");
        ICONS.put("scissors", "Tijeras");
        ICONS.put("palette", "Arte / Colores");
        ICONS.put("paper", "Papel / Hojas");
        ICONS.put("folder", "Folder");
        ICONS.put("printer", "Impresión");
        ICONS.put("computer", "Computadora");
        ICONS.put("scanner", "Escáner");
        ICONS.put("binding", "Engargolado");
        ICONS.put("photo", "Fotografía");
    }

    private static final String LABEL_STYLE = "-fx-font-size: 12px; -fx-font-weight: 600; -fx-text-fill: #35527A;";

    private final Supplier<String> nextIdSupplier;
    private final Consumer<Product> onSave;

    private final TextField txtId = new TextField();
    private final TextField txtName = new TextField();
    private final TextField txtDescription = new TextField();
    private final TextField txtPrice = new TextField();
    private final ComboBox<Category> cmbCategory = new ComboBox<>();
    private final ComboBox<String> cmbIcon = new ComboBox<>();
    private final Label lblMessage = new Label();

    private String suggestedId = "";

    /**
     * @param nextIdSupplier devuelve el siguiente código libre sugerido
     * @param onSave         da de alta el producto; puede lanzar {@link IllegalArgumentException}
     */
    public NewProductPanel(Supplier<String> nextIdSupplier, Consumer<Product> onSave) {
        this.nextIdSupplier = Objects.requireNonNull(nextIdSupplier, "nextIdSupplier");
        this.onSave = Objects.requireNonNull(onSave, "onSave");

        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        setStyle("-fx-background: transparent; -fx-background-color: transparent;");

        VBox card = buildCard();
        card.setMaxWidth(720.0);
        VBox holder = new VBox(card);
        holder.setAlignment(Pos.TOP_LEFT);
        setContent(holder);

        resetForm();
    }

    private VBox buildCard() {
        Label title = new Label("Nuevo producto");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: 700; -fx-text-fill: #0C2340;");
        Label subtitle = new Label("Registra un artículo para que aparezca en el catálogo y se pueda vender.");
        subtitle.setStyle("-fx-font-size: 12px; -fx-text-fill: #6882A6;");

        txtId.setPromptText("Código / SKU");
        txtName.setPromptText("Nombre comercial");
        txtDescription.setPromptText("Descripción corta (opcional)");
        txtPrice.setPromptText("0.00");

        cmbCategory.getItems().setAll(ASSIGNABLE_CATEGORIES);
        cmbCategory.setPromptText("Selecciona una categoría");
        cmbCategory.setMaxWidth(Double.MAX_VALUE);
        cmbCategory.setConverter(new StringConverter<>() {
            @Override
            public String toString(Category category) {
                return category == null ? "" : category.getDisplayName();
            }

            @Override
            public Category fromString(String string) {
                return null;
            }
        });

        cmbIcon.getItems().setAll(ICONS.keySet());
        cmbIcon.setMaxWidth(Double.MAX_VALUE);
        cmbIcon.setConverter(new StringConverter<>() {
            @Override
            public String toString(String iconName) {
                return iconName == null ? "" : ICONS.getOrDefault(iconName, iconName);
            }

            @Override
            public String fromString(String string) {
                return null;
            }
        });

        txtId.setMaxWidth(Double.MAX_VALUE);
        txtPrice.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = new GridPane();
        grid.setHgap(16.0);
        grid.setVgap(12.0);
        ColumnConstraints col = new ColumnConstraints();
        col.setPercentWidth(50.0);
        col.setHgrow(Priority.ALWAYS);
        ColumnConstraints col2 = new ColumnConstraints();
        col2.setPercentWidth(50.0);
        col2.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(col, col2);

        grid.add(field("Código / SKU", txtId), 0, 0);
        grid.add(field("Precio (antes de IVA)", txtPrice), 1, 0);
        grid.add(field("Nombre", txtName), 0, 1, 2, 1);
        grid.add(field("Descripción", txtDescription), 0, 2, 2, 1);
        grid.add(field("Categoría", cmbCategory), 0, 3);
        grid.add(field("Icono", cmbIcon), 1, 3);

        Button btnSave = new Button("Guardar producto");
        btnSave.setStyle("-fx-background-color: #D83244; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 9px 22px; -fx-cursor: hand;");
        btnSave.setDefaultButton(true);
        btnSave.setOnAction(e -> handleSave());

        Button btnClear = new Button("Limpiar");
        btnClear.setStyle("-fx-background-color: #164282; -fx-text-fill: white; -fx-font-weight: 700;"
                + " -fx-background-radius: 8px; -fx-padding: 9px 22px; -fx-cursor: hand;");
        btnClear.setOnAction(e -> {
            resetForm();
            showMessage("", false);
        });

        HBox actions = new HBox(10.0, btnSave, btnClear);
        actions.setAlignment(Pos.CENTER_LEFT);

        lblMessage.setWrapText(true);
        lblMessage.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 600;");
        lblMessage.setManaged(false);
        lblMessage.setVisible(false);

        VBox card = new VBox(16.0, new VBox(3.0, title, subtitle), grid, actions, lblMessage);
        card.setPadding(new Insets(22.0));
        card.setStyle("-fx-background-color: white; -fx-background-radius: 14px;");
        return card;
    }

    private VBox field(String labelText, javafx.scene.Node input) {
        Label label = new Label(labelText);
        label.setStyle(LABEL_STYLE);
        VBox box = new VBox(5.0, label, input);
        box.setFillWidth(true);
        return box;
    }

    /**
     * Refresca el código sugerido al mostrar la pestaña, solo si el usuario no escribió uno propio.
     */
    public void prepareForm() {
        String current = txtId.getText();
        if (current == null || current.isBlank() || current.equals(suggestedId)) {
            suggestedId = nextIdSupplier.get();
            txtId.setText(suggestedId);
        }
    }

    private void resetForm() {
        suggestedId = nextIdSupplier.get();
        txtId.setText(suggestedId);
        txtName.clear();
        txtDescription.clear();
        txtPrice.clear();
        cmbCategory.getSelectionModel().clearSelection();
        cmbIcon.getSelectionModel().select("paper");
    }

    private void handleSave() {
        Category category = cmbCategory.getValue();
        if (category == null) {
            showMessage("Selecciona una categoría.", true);
            return;
        }
        BigDecimal price;
        try {
            String raw = txtPrice.getText() == null ? "" : txtPrice.getText()
                    .replace("$", "").replace(",", "").trim();
            price = new BigDecimal(raw);
        } catch (NumberFormatException ex) {
            showMessage("Escribe un precio válido (por ejemplo 12.50).", true);
            return;
        }

        try {
            Product product = new Product(
                    txtId.getText() == null ? "" : txtId.getText(),
                    txtName.getText() == null ? "" : txtName.getText(),
                    txtDescription.getText(),
                    price,
                    category,
                    cmbIcon.getValue()
            );
            onSave.accept(product);
            showMessage("Producto «" + product.name() + "» agregado al catálogo.", false);
            resetForm();
        } catch (IllegalArgumentException ex) {
            showMessage(ex.getMessage(), true);
        }
    }

    private void showMessage(String text, boolean error) {
        boolean visible = text != null && !text.isBlank();
        lblMessage.setText(text);
        lblMessage.setVisible(visible);
        lblMessage.setManaged(visible);
        lblMessage.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 600; -fx-text-fill: "
                + (error ? "#D83244" : "#1B8A4B") + ";");
    }
}