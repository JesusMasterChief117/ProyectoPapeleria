package com.paperstation.pos.db;

import com.paperstation.pos.model.Category;
import com.paperstation.pos.model.Product;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Catálogo de productos y servicios ({@code catalogo_productos_servicios}). */
public final class ProductDao {

    private static final Logger logger = LoggerFactory.getLogger(ProductDao.class);

    private static final String SELECT_ALL = """
            SELECT codigo_barras, nombre, descripcion, precio_venta, categoria, icono
              FROM catalogo_productos_servicios
             ORDER BY id_item
            """;

    private static final String INSERT = """
            INSERT INTO catalogo_productos_servicios
                   (codigo_barras, nombre, descripcion, tipo, categoria, icono, precio_venta, stock_actual)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final Database db;

    public ProductDao(Database db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** Todos los artículos del catálogo, en orden de alta. */
    public List<Product> findAll() {
        return db.execute(c -> {
            List<Product> result = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_ALL);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        result.add(new Product(
                                rs.getString("codigo_barras"),
                                rs.getString("nombre"),
                                rs.getString("descripcion"),
                                rs.getBigDecimal("precio_venta"),
                                Category.valueOf(rs.getString("categoria")),
                                rs.getString("icono")));
                    } catch (IllegalArgumentException ex) {
                        logger.warn("Artículo {} ignorado por datos inválidos: {}",
                                rs.getString("codigo_barras"), ex.getMessage());
                    }
                }
            }
            return result;
        });
    }

    /** Alta de un producto nuevo; falla si el código ya existe. */
    public void insert(Product product) {
        db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(INSERT)) {
                bind(ps, product);
                ps.executeUpdate();
            }
            return null;
        });
    }

    /** Carga inicial: inserta los que no existan y respeta los que ya están. */
    public void seed(List<Product> products) {
        db.inTransaction(c -> {
            for (Product p : products) {
                insertIfAbsent(c, p);
            }
            return null;
        });
    }

    // ------------------------------------------------------------ uso interno del paquete

    /** Id numérico del artículo con ese código de barras, o {@code null} si no existe. */
    static Integer findItemId(Connection c, String barcode) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id_item FROM catalogo_productos_servicios WHERE codigo_barras = ?")) {
            ps.setString(1, barcode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    static void insertIfAbsent(Connection c, Product p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(INSERT + " ON CONFLICT (codigo_barras) DO NOTHING")) {
            bind(ps, p);
            ps.executeUpdate();
        }
    }

    private static void bind(PreparedStatement ps, Product p) throws SQLException {
        boolean service = isService(p.category());
        ps.setString(1, p.id());
        ps.setString(2, p.name());
        ps.setString(3, p.description());
        ps.setString(4, service ? "Servicio" : "Producto");
        ps.setString(5, p.category().name());
        ps.setString(6, p.iconName());
        ps.setBigDecimal(7, p.price());
        if (service) {
            ps.setNull(8, Types.NUMERIC);          // los servicios no llevan inventario
        } else {
            ps.setBigDecimal(8, BigDecimal.ZERO);
        }
    }

    private static boolean isService(Category category) {
        return category == Category.CIBERCAFE || category == Category.COPIAS_E_IMPRESIONES;
    }
}