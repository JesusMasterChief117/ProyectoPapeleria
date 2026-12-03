package com.paperstation.pos.db;

import com.paperstation.pos.model.Category;
import com.paperstation.pos.model.Order;
import com.paperstation.pos.model.OrderItem;
import com.paperstation.pos.model.Product;
import com.paperstation.pos.service.CartTotals;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Guarda y consulta ventas ({@code ventas} + {@code detalle_ventas}). */
public final class SaleDao {

    /** Las rentas de equipo se crean en la UI con ids «RENTA-&lt;idSesion&gt;-&lt;ms&gt;» y no existen en el catálogo. */
    private static final String RENTAL_PREFIX = "RENTA-";
    private static final Pattern RENTAL_SESSION = Pattern.compile("^RENTA-(\\d+)-\\d+$");
    /** Artículo del catálogo al que se asocian las rentas de equipo. */
    private static final String RENTAL_ITEM_CODE = "7501013";

    private final Database db;

    public SaleDao(Database db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** Guarda la venta completa (encabezado, líneas y vínculo con sesiones del ciber) en una transacción. */
    public void save(Order order) {
        save(order, null);
    }

    /**
     * @param paymentMethod forma de pago ({@code "Efectivo"}, {@code "Tarjeta"}…) o {@code null} si no se capturó
     */
    public void save(Order order, String paymentMethod) {
        Objects.requireNonNull(order, "order");
        db.inTransaction(c -> {
            int userId = findOrCreateUser(c, order.cashierName());
            int saleId = insertSale(c, order, paymentMethod, userId);
            for (OrderItem line : order.items()) {
                insertLine(c, saleId, line);
                linkRentalSession(c, saleId, line.product().id());
            }
            return null;
        });
    }

    /** Las últimas {@code limit} ventas, la más reciente primero (mismo orden que el historial de la app). */
    public List<Order> findRecent(int limit) {
        return db.execute(c -> {
            Map<Integer, SaleHeader> headers = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT v.id_venta, v.folio, v.fecha_hora, v.subtotal, v.descuento, v.iva, v.total, u.nombre
                      FROM ventas v JOIN usuarios u ON u.id_usuario = v.id_usuario
                     ORDER BY v.fecha_hora DESC, v.id_venta DESC
                     LIMIT ?
                    """)) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        headers.put(rs.getInt("id_venta"), new SaleHeader(
                                rs.getString("folio"),
                                rs.getString("nombre"),
                                rs.getTimestamp("fecha_hora").toLocalDateTime(),
                                new CartTotals(rs.getBigDecimal("subtotal"), rs.getBigDecimal("descuento"),
                                        rs.getBigDecimal("iva"), rs.getBigDecimal("total"))));
                    }
                }
            }
            if (headers.isEmpty()) {
                return new ArrayList<Order>();
            }

            Map<Integer, List<OrderItem>> lines = new LinkedHashMap<>();
            Array ids = c.createArrayOf("integer", headers.keySet().toArray());
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT d.id_venta, d.cantidad, d.precio_unitario,
                           p.codigo_barras, p.nombre, p.descripcion, p.precio_venta, p.categoria, p.icono
                      FROM detalle_ventas d JOIN catalogo_productos_servicios p ON p.id_item = d.id_item
                     WHERE d.id_venta = ANY (?)
                     ORDER BY d.id_detalle
                    """)) {
                ps.setArray(1, ids);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Product product = new Product(
                                rs.getString("codigo_barras"), rs.getString("nombre"), rs.getString("descripcion"),
                                rs.getBigDecimal("precio_venta"), Category.valueOf(rs.getString("categoria")),
                                rs.getString("icono"));
                        int quantity = Math.max(1, rs.getBigDecimal("cantidad").intValue());
                        lines.computeIfAbsent(rs.getInt("id_venta"), k -> new ArrayList<>())
                                .add(new OrderItem(product, quantity, rs.getBigDecimal("precio_unitario")));
                    }
                }
            }

            List<Order> orders = new ArrayList<>();
            headers.forEach((id, h) -> {
                List<OrderItem> items = lines.get(id);
                if (items != null && !items.isEmpty()) {
                    orders.add(new Order(h.folio(), h.cashier(), h.date(), items, h.totals()));
                }
            });
            return orders;
        });
    }

    // ------------------------------------------------------------------ pasos de save()

    private record SaleHeader(String folio, String cashier, java.time.LocalDateTime date, CartTotals totals) {
    }

    private static int findOrCreateUser(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id_usuario FROM usuarios WHERE nombre = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO usuarios (nombre, rol) VALUES (?, 'Cajero') RETURNING id_usuario")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static int insertSale(Connection c, Order o, String paymentMethod, int userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO ventas (folio, fecha_hora, subtotal, descuento, iva, total, metodo_pago, id_usuario)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id_venta
                """)) {
            ps.setString(1, o.orderId());
            ps.setTimestamp(2, Timestamp.valueOf(o.date()));
            ps.setBigDecimal(3, o.subtotal());
            ps.setBigDecimal(4, o.discount());
            ps.setBigDecimal(5, o.tax());
            ps.setBigDecimal(6, o.total());
            ps.setString(7, paymentMethod);
            ps.setInt(8, userId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static void insertLine(Connection c, int saleId, OrderItem line) throws SQLException {
        int itemId = resolveItemId(c, line.product());
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO detalle_ventas (id_venta, id_item, cantidad, precio_unitario, subtotal)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            ps.setInt(1, saleId);
            ps.setInt(2, itemId);
            ps.setBigDecimal(3, BigDecimal.valueOf(line.quantity()));
            ps.setBigDecimal(4, line.unitPrice());
            ps.setBigDecimal(5, line.lineTotal());
            ps.executeUpdate();
        }
    }

    /** Id del artículo en la BD; si no existe (p. ej. se vendió en modo sin conexión) se da de alta. */
    private static int resolveItemId(Connection c, Product product) throws SQLException {
        boolean rental = product.id().startsWith(RENTAL_PREFIX);
        String code = rental ? RENTAL_ITEM_CODE : product.id();

        Integer id = ProductDao.findItemId(c, code);
        if (id != null) return id;

        Product toInsert = rental
                ? new Product(RENTAL_ITEM_CODE, "Renta PC / Internet (1 Hora)",
                        "Estación de cómputo con fibra óptica", new BigDecimal("20.00"), Category.CIBERCAFE, "computer")
                : product;
        ProductDao.insertIfAbsent(c, toInsert);
        return Objects.requireNonNull(ProductDao.findItemId(c, code), "no se pudo dar de alta " + code);
    }

    /** Si la línea es la renta de un equipo, liga la sesión del ciber con esta venta. */
    private static void linkRentalSession(Connection c, int saleId, String productId) throws SQLException {
        Matcher m = RENTAL_SESSION.matcher(productId);
        if (!m.matches()) return;
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE sesiones_ciber SET id_venta = ? WHERE id_sesion = ? AND id_venta IS NULL")) {
            ps.setInt(1, saleId);
            ps.setLong(2, Long.parseLong(m.group(1)));
            ps.executeUpdate();
        }
    }
}