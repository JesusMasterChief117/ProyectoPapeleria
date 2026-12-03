package com.paperstation.pos.service;

import com.paperstation.pos.db.DataAccessException;
import com.paperstation.pos.db.ProductDao;
import com.paperstation.pos.model.Category;
import com.paperstation.pos.model.Product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Servicio encargado de gestionar el inventario y búsqueda de artículos de papelería.
 *
 * <p>El {@link Product#id()} funciona como SKU/código de barras, por lo que también es la
 * clave usada por el escáner.</p>
 */
public class InventoryService {

    /** Catálogo de arranque: se usa sin base de datos o para sembrar una BD vacía. */
    private static List<Product> defaultCatalog() {
        return List.of(
            new Product("7501001", "Cuaderno Profesional Raya Scribe 100h", "Cuaderno cosido, raya, 100 hojas", new BigDecimal("28.50"), Category.ESCOLAR, "notebook"),
            new Product("7501002", "Cuaderno Profesional Cuadro 7mm 100h", "Cuaderno cosido, cuadro chico, 100 hojas", new BigDecimal("28.50"), Category.ESCOLAR, "notebook"),
            new Product("7501003", "Bolígrafo BIC Cristal Mediano Azul", "Punto mediano 1.0 mm, tinta azul", new BigDecimal("8.00"), Category.ESCRITURA, "pen"),
            new Product("7501004", "Bolígrafo BIC Cristal Mediano Negro", "Punto mediano 1.0 mm, tinta negra", new BigDecimal("8.00"), Category.ESCRITURA, "pen"),
            new Product("7501005", "Plumón Permanente Sharpie Negro", "Punto fino, tinta permanente", new BigDecimal("24.00"), Category.ESCRITURA, "marker"),
            new Product("7501006", "Lápiz Adhesivo Pritt 42g Original", "Pegamento en barra lavable", new BigDecimal("35.00"), Category.ESCOLAR, "glue"),
            new Product("7501007", "Tijeras Escolares Maped Punta Roma", "Tijeras de seguridad 13 cm", new BigDecimal("22.50"), Category.ESCOLAR, "scissors"),
            new Product("7501008", "Caja Colores Prismacolor Junior 24pz", "Lápices de colores, 24 piezas", new BigDecimal("185.00"), Category.ARTE, "palette"),
            new Product("7501009", "Resma Papel Bond Carta 500 Hojas 75g", "Papel blanco multiusos tamaño carta", new BigDecimal("115.00"), Category.OFICINA, "paper"),
            new Product("7501010", "Folder Tamaño Carta Crema c/10", "Paquete con 10 folders", new BigDecimal("25.00"), Category.OFICINA, "folder"),
            new Product("7501011", "Copia Fotostática B/N Carta", "Copia blanco y negro por cara", new BigDecimal("1.00"), Category.COPIAS_E_IMPRESIONES, "copy"),
            new Product("7501012", "Impresión Color Láser Carta", "Impresión a color por cara", new BigDecimal("5.00"), Category.COPIAS_E_IMPRESIONES, "printer"),
            new Product("7501013", "Renta PC / Internet (1 Hora)", "Estación de cómputo con fibra óptica", new BigDecimal("20.00"), Category.CIBERCAFE, "computer"),
            new Product("7501014", "Escaneo Digital a PDF / USB", "Digitalización a color 300 DPI por hoja", new BigDecimal("6.00"), Category.CIBERCAFE, "scanner"),
            new Product("7501015", "Engargolado Plástico + Pastas", "Arillo plástico y pastas hasta 100 hojas", new BigDecimal("38.00"), Category.CIBERCAFE, "binding"),
            new Product("7501016", "Impresión Fotográfica 4x6\" Glossy", "Papel fotográfico brillante de 260g", new BigDecimal("12.00"), Category.CIBERCAFE, "photo")
        );
    }

    private final List<Product> catalog = new ArrayList<>();

    /** {@code null} = trabajar solo en memoria (sin base de datos). */
    private final ProductDao productDao;

    /** Catálogo en memoria (sin base de datos). */
    public InventoryService() {
        this(null);
    }

    /**
     * Catálogo respaldado por PostgreSQL. Si la tabla está vacía se siembra con el catálogo por defecto.
     *
     * @throws DataAccessException si no se puede leer la base de datos
     */
    public InventoryService(ProductDao productDao) {
        this.productDao = productDao;
        if (productDao == null) {
            catalog.addAll(defaultCatalog());
            return;
        }
        List<Product> stored = productDao.findAll();
        if (stored.isEmpty()) {
            List<Product> defaults = defaultCatalog();
            productDao.seed(defaults);
            catalog.addAll(defaults);
        } else {
            catalog.addAll(stored);
        }
    }

    public List<Product> getAllProducts() {
        return Collections.unmodifiableList(catalog);
    }

    /**
     * Da de alta un producto nuevo en el catálogo.
     *
     * @throws IllegalArgumentException si el producto es nulo o ya existe uno con el mismo id/SKU
     */
    public void addProduct(Product product) {
        if (product == null) {
            throw new IllegalArgumentException("El producto no puede ser nulo");
        }
        if (findById(product.id()).isPresent()) {
            throw new IllegalArgumentException("Ya existe un producto con el código " + product.id());
        }
        if (productDao != null) {
            try {
                productDao.insert(product);
            } catch (DataAccessException ex) {
                // la UI ya muestra IllegalArgumentException en el formulario de producto nuevo
                throw new IllegalArgumentException("No se pudo guardar en la base de datos: " + ex.getMessage(), ex);
            }
        }
        catalog.add(product);
    }

    /** Sugiere el siguiente código libre (último código numérico + 1) para un producto nuevo. */
    public String nextAvailableId() {
        long max = 7_500_000L;
        for (Product p : catalog) {
            try {
                max = Math.max(max, Long.parseLong(p.id()));
            } catch (NumberFormatException ignored) {
                // ids no numéricos no participan en la secuencia
            }
        }
        return String.valueOf(max + 1);
    }

    public List<Product> search(String query, Category category) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return catalog.stream()
                .filter(p -> matchesCategory(p, category))
                .filter(p -> normalized.isEmpty() ||
                        p.name().toLowerCase(Locale.ROOT).contains(normalized) ||
                        p.description().toLowerCase(Locale.ROOT).contains(normalized) ||
                        p.id().toLowerCase(Locale.ROOT).contains(normalized))
                .toList();
    }

    private boolean matchesCategory(Product product, Category filter) {
        if (filter == null || filter == Category.TODOS) {
            return true;
        }
        if (filter == Category.PAPELERIA) {
            return product.category() == Category.PAPELERIA
                    || product.category() == Category.ESCOLAR
                    || product.category() == Category.ESCRITURA
                    || product.category() == Category.ARTE
                    || product.category() == Category.OFICINA;
        }
        if (filter == Category.CIBERCAFE) {
            return product.category() == Category.CIBERCAFE
                    || product.category() == Category.COPIAS_E_IMPRESIONES;
        }
        return product.category() == filter;
    }

    /** Búsqueda exacta por id/SKU (entrada del escáner). */
    public Optional<Product> findById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        String key = id.trim();
        return catalog.stream()
                .filter(p -> p.id().equalsIgnoreCase(key))
                .findFirst();
    }

    /** Alias de conveniencia para findById */
    public Optional<Product> findByBarcode(String barcode) {
        return findById(barcode);
    }
    
    /**
 * Orden de los productos con atajo de teclado.
 * Posición 1 = tecla 1, ... posición 10 = tecla 0, posición 11 = Shift+1, etc.
 * Para cambiar un atajo, cambia el código de lugar. Los códigos que no existan se ignoran.
 */
private static final List<String> SHORTCUT_IDS = List.of(
        "7501001", "7501002", "7501003", "7501004", "7501005",
        "7501006", "7501007", "7501008", "7501009", "7501010",
        "7501011", "7501012", "7501013", "7501014", "7501015", "7501016"
);

/** Producto asignado a una posición de atajo (0 = primera). Vacío si no hay ninguno. */
public Optional<Product> findByShortcutSlot(int slot) {
    if (slot < 0 || slot >= SHORTCUT_IDS.size()) {
        return Optional.empty();
    }
    return findById(SHORTCUT_IDS.get(slot));
}
}