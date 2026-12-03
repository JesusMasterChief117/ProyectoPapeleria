package com.paperstation.pos;

import com.paperstation.pos.db.Database;
import com.paperstation.pos.db.ProductDao;
import com.paperstation.pos.db.SaleDao;
import com.paperstation.pos.db.StationDao;
import com.paperstation.pos.model.Order;
import com.paperstation.pos.service.CartService;
import com.paperstation.pos.service.InventoryService;
import com.paperstation.pos.service.StationService;
import com.paperstation.pos.ui.controller.PosController;
import javafx.application.Application;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;

/**
 * Aplicación principal de JavaFX para PaperStation POS.
 */
public class PaperStationApp extends Application {

    private static final Logger logger = LoggerFactory.getLogger(PaperStationApp.class);

    public static final double DEFAULT_WIDTH = 1280;
    public static final double DEFAULT_HEIGHT = 800;
    public static final double MIN_WIDTH = 1100;
    public static final double MIN_HEIGHT = 720;

    /** Cuántas ventas anteriores se cargan en el Historial al abrir la app. */
    private static final int HISTORY_LIMIT = 200;

    private PosController mainController;

    @Override
    public void start(Stage primaryStage) {
        logger.info("Iniciando PaperStation POS...");

        try {
            URL fxmlLocation = getClass().getResource("/com/paperstation/pos/ui/view/PosView.fxml");
            if (fxmlLocation == null) {
                throw new IllegalStateException("No se encontró el archivo FXML principal en /com/paperstation/pos/ui/view/PosView.fxml");
            }

            CartService cartService = new CartService();
            InventoryService inventoryService;
            StationService stationService;

            Database database = Database.fromConfig();
            try {
                database.checkConnection();
                ProductDao productDao = new ProductDao(database);
                SaleDao saleDao = new SaleDao(database);
                StationDao stationDao = new StationDao(database);

                inventoryService = new InventoryService(productDao);
                stationService = new StationService(stationDao);
                cartService.loadHistory(saleDao.findRecent(HISTORY_LIMIT));
                // se registra DESPUÉS de cargar el historial para no volver a guardar ventas viejas
                cartService.getOrderHistory().addListener(saveNewSales(saleDao));
                logger.info("Base de datos conectada: {}", database.describe());
            } catch (RuntimeException ex) {
                logger.error("No se pudo usar la base de datos ({})", database.describe(), ex);
                showDatabaseWarning(database, ex);
                inventoryService = new InventoryService();
                stationService = new StationService();
            }
            final InventoryService inventory = inventoryService;   // copias finales para usarlas en la lambda
            final StationService stations = stationService;

            FXMLLoader loader = new FXMLLoader(fxmlLocation);
            loader.setControllerFactory(type -> {
                if (type == PosController.class) {
                    mainController = new PosController(inventory, cartService, stations);
                    return mainController;
                }
                try {
                    return type.getDeclaredConstructor().newInstance();
                } catch (ReflectiveOperationException ex) {
                    throw new RuntimeException("No se pudo instanciar el controlador: " + type.getName(), ex);
                }
            });

            Parent root = loader.load();

            Scene scene = new Scene(root, DEFAULT_WIDTH, DEFAULT_HEIGHT);

            // Cargar hoja de estilo global unificada del sistema de diseño (pos-theme.css)
            URL cssLocation = getClass().getResource("/com/paperstation/pos/ui/css/pos-theme.css");
            if (cssLocation != null) {
                scene.getStylesheets().add(cssLocation.toExternalForm());
            } else {
                logger.warn("No se encontró la hoja de estilos pos-theme.css");
            }

            // Configuración de ventana estable y responsiva
            primaryStage.setTitle("PaperStation POS - Terminal de Ventas");
            primaryStage.setScene(scene);
            primaryStage.setMinWidth(MIN_WIDTH);
            primaryStage.setMinHeight(MIN_HEIGHT);
            primaryStage.setWidth(DEFAULT_WIDTH);
            primaryStage.setHeight(DEFAULT_HEIGHT);
            
            // Centrar ventana en pantalla de forma suave
            primaryStage.centerOnScreen();

            primaryStage.show();
            logger.info("Ventana principal cargada exitosamente ({}x{})", DEFAULT_WIDTH, DEFAULT_HEIGHT);

        } catch (IOException e) {
            logger.error("Error al cargar la interfaz inicial de PaperStation", e);
            throw new RuntimeException("Fallo al inicializar PaperStation POS", e);
        }
    }

    /** Guarda en la BD cada venta nueva que aparece en el historial al cobrar. */
    private ListChangeListener<Order> saveNewSales(SaleDao saleDao) {
        return change -> {
            while (change.next()) {
                if (!change.wasAdded()) {
                    continue;
                }
                for (Order order : change.getAddedSubList()) {
                    try {
                        saleDao.save(order);
                    } catch (RuntimeException ex) {
                        logger.error("No se pudo guardar la venta {}", order.orderId(), ex);
                        Alert alert = new Alert(Alert.AlertType.ERROR,
                                "La venta " + order.orderId() + " se cobró pero NO se guardó en la base de datos.\n"
                                        + "Anota el folio y el total (" + order.total() + ") y revisa la conexión.\n\n"
                                        + ex.getMessage(), ButtonType.OK);
                        alert.setHeaderText("Error al guardar la venta");
                        alert.show();
                    }
                }
            }
        };
    }

    private void showDatabaseWarning(Database database, RuntimeException ex) {
        Alert alert = new Alert(Alert.AlertType.WARNING,
                "No se pudo conectar a la base de datos:\n" + database.describe() + "\n\n" + ex.getMessage()
                        + "\n\nLa app abrirá en modo sin conexión: las ventas y sesiones NO se guardarán.",
                ButtonType.OK);
        alert.setHeaderText("Sin base de datos");
        alert.showAndWait();
    }

    @Override
    public void stop() {
        logger.info("Cerrando PaperStation POS y liberando recursos...");
        if (mainController != null) {
            mainController.dispose();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}