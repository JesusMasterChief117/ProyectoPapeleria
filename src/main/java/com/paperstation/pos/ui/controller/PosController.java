package com.paperstation.pos.ui.controller;

import com.paperstation.pos.model.Category;
import com.paperstation.pos.model.Product;
import com.paperstation.pos.service.CartService;
import com.paperstation.pos.service.InventoryService;
import com.paperstation.pos.service.StationCharge;
import com.paperstation.pos.service.StationService;
import com.paperstation.pos.ui.component.CatalogGrid;
import com.paperstation.pos.ui.component.CheckoutPanel;
import com.paperstation.pos.ui.component.HistoryPanel;
import com.paperstation.pos.ui.component.NewProductPanel;
import com.paperstation.pos.ui.component.StationsPanel;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * Controlador principal de la terminal de punto de venta (POS).
 *
 * <p>Coordina el panel superior de navegación (pestañas trapezoidales de alto contraste
 * {@code Papelería}, {@code Cibercafé}, {@code Equipos}, {@code Historial}, {@code Nuevo producto}
 * y barra de búsqueda redondeada), la grilla responsiva {@link CatalogGrid} con tarjetas
 * {@code ProductCardNode}, el tablero de equipos {@link StationsPanel}, el {@link HistoryPanel}
 * de ventas, el formulario {@link NewProductPanel} y el {@link CheckoutPanel} enlazado a la
 * misma instancia de {@link CartService}.</p>
 */
public class PosController implements Initializable {

    private static final Logger logger = LoggerFactory.getLogger(PosController.class);
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM yyyy - HH:mm:ss", Locale.of("es", "MX"));
    private static final String CASHIER_NAME = "Admin";

    private static final String REGISTER_ID = "Caja 01";

    /**
     * Secciones de la barra de pestañas. Las de catálogo filtran por {@link Category};
     * las demás ({@code category == null}) muestran un panel propio en lugar de la grilla.
     */
    private enum Section {
        PAPELERIA("Papelería", Category.PAPELERIA),
        CIBERCAFE("Centro de Copiado", Category.CIBERCAFE),
        EQUIPOS("Equipos", null),
        HISTORIAL("Historial", null),
        NUEVO_PRODUCTO("Nuevo producto", null);

        private final String displayName;
        private final Category category;

        Section(String displayName, Category category) {
            this.displayName = displayName;
            this.category = category;
        }

        boolean isCatalog() {
            return category != null;
        }
    }

    @FXML private BorderPane rootPane;
    @FXML private Label lblDateTime;
    @FXML private HBox searchPillBox;
    @FXML private TextField txtSearch;
    @FXML private Button btnClearSearch;
    @FXML private HBox categoryBar;
    @FXML private StackPane contentPane;
    @FXML private CatalogGrid catalogGrid;
    @FXML private Label lblStatusMessage;

    // Panel izquierdo: carrito y cobro
    @FXML private CheckoutPanel checkoutPanel;

    private final InventoryService inventoryService;
    private final CartService cartService;
    private final StationService stationService;
    private Section selectedSection = Section.PAPELERIA;
    private HistoryPanel historyPanel;
    private NewProductPanel newProductPanel;
    private StationsPanel stationsPanel;
    private Timeline liveClock;
    /** Tab funciona como tecla modificadora(Teclas de acceso rapido)*/
private boolean tabHeld = false;
    /** Constructor por defecto requerido por FXML si no se especifica ControllerFactory. */
    public PosController() {
        this(new InventoryService(), new CartService());
    }

    /** Constructor con inyección de dependencias para pruebas y configuración explícita. */
    public PosController(InventoryService inventoryService, CartService cartService) {
        this(inventoryService, cartService, null);
    }

    /** Igual que el anterior, pero con el servicio de equipos (p. ej. respaldado por la base de datos). */
    public PosController(InventoryService inventoryService, CartService cartService, StationService stationService) {
        this.inventoryService = inventoryService != null ? inventoryService : new InventoryService();
        this.cartService = cartService != null ? cartService : new CartService();
        this.stationService = stationService != null ? stationService : new StationService();
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        initLiveClock();
        initCheckoutPanel();
        initSectionPanels();
        initNavigationTabs();
        initSearchBarListeners();
        showSectionContent();
        setupKeyboardShortcuts();

        // Foco inicial automático en el buscador/escáner
        txtSearch.requestFocus();
        logger.info("PosController inicializado con éxito.");
    }

    private void initLiveClock() {
        liveClock = new Timeline(new KeyFrame(Duration.ZERO, e -> {
            lblDateTime.setText(LocalDateTime.now().format(DATE_TIME_FORMAT));
        }), new KeyFrame(Duration.seconds(1)));
        liveClock.setCycleCount(Animation.INDEFINITE);
        liveClock.play();
    }

    /**
     * Detiene los temporizadores activos y libera recursos de los subcomponentes al cerrar la aplicación.
     */
    public void dispose() {
        if (liveClock != null) {
            liveClock.stop();
        }
        if (stationsPanel != null) {
            stationsPanel.dispose();
        }
        if (checkoutPanel != null) {
            checkoutPanel.dispose();
        }
    }

    private void initCheckoutPanel() {
        checkoutPanel.bindCartService(cartService);
        checkoutPanel.setCashierName(CASHIER_NAME);
        checkoutPanel.setOnStatusMessage(this::setStatusMessage);
        checkoutPanel.setAfterActionFocusCallback(() -> txtSearch.requestFocus());
    }

    /** Crea los paneles de Historial y Nuevo producto y los apila junto a la grilla del catálogo. */
    private void initSectionPanels() {
        historyPanel = new HistoryPanel(cartService.getOrderHistory(), REGISTER_ID);
        newProductPanel = new NewProductPanel(inventoryService::nextAvailableId, this::registerNewProduct);
        stationService.setPersistenceErrorHandler(this::setStatusMessage);
        stationsPanel = new StationsPanel(stationService, this::addStationChargeToCart);
        contentPane.getChildren().addAll(stationsPanel, historyPanel, newProductPanel);
        // El buscador se hace un poco más angosto para que quepan las cinco pestañas en pantallas de 1366 px
        searchPillBox.setStyle("-fx-min-width: 190px; -fx-pref-width: 230px;");
    }

    /**
     * Construye la barra de pestañas trapezoidales/asimétricas de alto contraste
     * (Papelería, Cibercafé, Historial, Nuevo producto), destacando la pestaña activa en rojo.
     */
    private void initNavigationTabs() {
        categoryBar.getChildren().clear();

        for (Section section : Section.values()) {
            Button tabBtn = new Button(section.displayName);
            tabBtn.getStyleClass().add("catalog-tab");
            tabBtn.setFocusTraversable(false);
            tabBtn.setStyle("-fx-padding: 10px 22px 9px 18px;"); // pestañas un poco más compactas

            if (section == selectedSection) {
                tabBtn.getStyleClass().add("catalog-tab-active");
            }

            tabBtn.setOnAction(e -> selectSection(section));
            categoryBar.getChildren().add(tabBtn);
        }
    }

    private void selectSection(Section section) {
        if (section == null) return;
        this.selectedSection = section;
        updateNavigationTabsStyle();
        showSectionContent();
    }

    private void updateNavigationTabsStyle() {
        Section[] sections = Section.values();
        for (int i = 0; i < sections.length && i < categoryBar.getChildren().size(); i++) {
            Button btn = (Button) categoryBar.getChildren().get(i);
            btn.getStyleClass().remove("catalog-tab-active");
            if (sections[i] == selectedSection) {
                btn.getStyleClass().add("catalog-tab-active");
            }
        }
    }

    /** Muestra solo el panel de la sección activa; el buscador aplica únicamente al catálogo. */
    private void showSectionContent() {
        boolean catalog = selectedSection.isCatalog();
        setNodeShown(catalogGrid, catalog);
        setNodeShown(stationsPanel, selectedSection == Section.EQUIPOS);
        setNodeShown(historyPanel, selectedSection == Section.HISTORIAL);
        setNodeShown(newProductPanel, selectedSection == Section.NUEVO_PRODUCTO);
        setNodeShown(searchPillBox, catalog);

        if (catalog) {
            refreshProductGrid();
            txtSearch.requestFocus();
        } else if (selectedSection == Section.NUEVO_PRODUCTO) {
            newProductPanel.prepareForm();
        }
    }

    private static void setNodeShown(javafx.scene.Node node, boolean shown) {
        if (node == null) return;
        node.setVisible(shown);
        node.setManaged(shown);
    }

    /**
     * Convierte el cobro por tiempo de un equipo en una línea del ticket actual
     * («Renta PC 01 (37 min)») para que reciba IVA, descuentos y se registre en el historial.
     *
     * @return {@code true} si la línea se agregó al ticket
     */
    private boolean addStationChargeToCart(StationCharge charge) {
        try {
            Product product = new Product(
                    rentalProductId(charge),
                    "Renta " + charge.stationName() + " (" + StationService.formatShort(charge.elapsed()) + ")",
                    "Cliente: " + charge.clientName() + " · " + charge.blocks()
                            + (charge.blocks() == 1 ? " bloque" : " bloques") + " de "
                            + StationService.BLOCK_MINUTES + " min · " + StationService.formatClock(charge.elapsed()),
                    charge.amount(),
                    Category.CIBERCAFE,
                    "computer");
            cartService.addProduct(product);
            stationService.markCharged(charge.stationName());
            setStatusMessage(charge.stationName() + " finalizada (" + StationService.formatShort(charge.elapsed())
                    + "): cobro de tiempo agregado al ticket.");
            return true;
        } catch (IllegalArgumentException ex) {
            setStatusMessage("No se pudo agregar el cobro de " + charge.stationName() + ": " + ex.getMessage());
            return false;
        }
    }

    /**
     * Id del artículo de renta: «RENTA-&lt;idSesion&gt;-&lt;ms&gt;». El id de sesión permite ligar
     * la venta con su registro en {@code sesiones_ciber} al guardarla.
     */
    private String rentalProductId(StationCharge charge) {
        long sessionId = stationService.sessionIdFor(charge.stationName());
        String key = sessionId > 0 ? String.valueOf(sessionId) : charge.stationName().replace(" ", "");
        return "RENTA-" + key + "-" + System.currentTimeMillis();
    }

    /** Alta de un producto desde el formulario; propaga {@link IllegalArgumentException} si es inválido. */
    private void registerNewProduct(Product product) {
        inventoryService.addProduct(product);
        setStatusMessage("Producto agregado al catálogo: " + product.name() + " (" + product.id() + ")");
    }

    private void initSearchBarListeners() {
        txtSearch.textProperty().addListener((obs, oldVal, newVal) -> {
            boolean hasText = newVal != null && !newVal.isEmpty();
            if (btnClearSearch != null) {
                btnClearSearch.setVisible(hasText);
                btnClearSearch.setManaged(hasText);
            }
            refreshProductGrid();
        });

        txtSearch.focusedProperty().addListener((obs, wasFocused, isNowFocused) -> {
            if (searchPillBox != null) {
                if (isNowFocused) {
                    if (!searchPillBox.getStyleClass().contains("search-pill-box-focused")) {
                        searchPillBox.getStyleClass().add("search-pill-box-focused");
                    }
                } else {
                    searchPillBox.getStyleClass().remove("search-pill-box-focused");
                }
            }
        });
    }

    @FXML
    private void onSearchTextChanged() {
        refreshProductGrid();
    }

    @FXML
    private void onClearSearchAction() {
        txtSearch.clear();
        txtSearch.requestFocus();
    }

    @FXML
    private void onSearchAction() {
        String input = txtSearch.getText().trim();
        if (input.isEmpty()) return;

        // Si coincide con el código exacto (id/SKU), agregar inmediatamente al ticket
        Optional<Product> directMatch = inventoryService.findById(input);
        if (directMatch.isPresent()) {
            addProductToCart(directMatch.get());
            txtSearch.clear();
            refreshProductGrid();
            return;
        }

        // Si solo hay un resultado filtrado, agregarlo
        List<Product> matches = inventoryService.search(input, selectedSection.category);
        if (matches.size() == 1) {
            addProductToCart(matches.getFirst());
            txtSearch.clear();
            refreshProductGrid();
        } else if (matches.isEmpty()) {
            setStatusMessage("No se encontró ningún artículo para: \"" + input + "\"");
        } else {
            setStatusMessage(matches.size() + " resultados: afina la búsqueda o elige un artículo del catálogo.");
        }
    }

    private void refreshProductGrid() {
        if (!selectedSection.isCatalog()) return;
        String query = txtSearch.getText();
        List<Product> products = inventoryService.search(query, selectedSection.category);
        catalogGrid.setProducts(products, this::addProductToCart);
    }

    private void addProductToCart(Product product) {
        try {
            cartService.addProduct(product);
            setStatusMessage("Agregado al ticket: " + product.name());
        } catch (IllegalArgumentException ex) {
            setStatusMessage(ex.getMessage());
        }
    }

   private void setupKeyboardShortcuts() {
    rootPane.addEventFilter(KeyEvent.KEY_RELEASED, event -> {
        if (event.getCode() == KeyCode.TAB) {
            tabHeld = false;
            event.consume();
        }
    });

    rootPane.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
        if (event.getCode() == KeyCode.TAB) {
            tabHeld = true;
            event.consume();   // evita que Tab mueva el foco
            return;
        }
        if (handleProductShortcut(event)) {
            event.consume();
            return;
        }

        if (event.getCode() == KeyCode.F2) {
            if (!selectedSection.isCatalog()) {
                selectSection(Section.PAPELERIA);
            }
            txtSearch.requestFocus();
            txtSearch.selectAll();
            event.consume();
        } else if (event.getCode() == KeyCode.ESCAPE && txtSearch.isFocused() && !txtSearch.getText().isEmpty()) {
            txtSearch.clear();
            event.consume();
        } else if (event.getCode() == KeyCode.F5) {
            if (!cartService.isEmpty()) {
                checkoutPanel.handleCancelAction();
                event.consume();
            }
        } else if (event.getCode() == KeyCode.F12) {
            if (!cartService.isEmpty()) {
                checkoutPanel.handleChargeAction();
                event.consume();
            }
        }
    });
}

   /**
 * Atajos de productos: Ctrl, Shift, Ctrl+Shift o Tab (mantenida) + tecla 0-9.
 * Solo actúan en las secciones de catálogo. Devuelve true si el evento se usó.
 */
private boolean handleProductShortcut(KeyEvent event) {
    if (!selectedSection.isCatalog()) return false;

    int digit = digitIndex(event.getCode());
    if (digit < 0 || event.isAltDown() || event.isMetaDown()) return false;

    boolean ctrl = event.isControlDown();
    boolean shift = event.isShiftDown();

    int bank;
    if (ctrl && shift)  bank = 2;
    else if (shift)     bank = 1;
    else if (ctrl)      bank = 0;
    else if (tabHeld)   bank = 3;
    else return false;

    Optional<Product> product = inventoryService.findByShortcutSlot(bank * 10 + digit);
    if (product.isEmpty()) {
        if (shift && !ctrl) {
            return false;   // Shift solo: deja escribir símbolos normalmente (!, ", #, ...)
        }
        setStatusMessage("No hay ningún producto asignado a este atajo.");
        return true;
    }

    addProductToCart(product.get());
    return true;
}

/** Posición 0-9 de las teclas 1,2,...,9,0 de la fila superior; -1 si no es un dígito. */
private static int digitIndex(KeyCode code) {
    return switch (code) {
        case DIGIT1 -> 0;
        case DIGIT2 -> 1;
        case DIGIT3 -> 2;
        case DIGIT4 -> 3;
        case DIGIT5 -> 4;
        case DIGIT6 -> 5;
        case DIGIT7 -> 6;
        case DIGIT8 -> 7;
        case DIGIT9 -> 8;
        case DIGIT0 -> 9;
        default -> -1;
    };
}
    private void setStatusMessage(String message) {
        lblStatusMessage.setText(message);
    }
}