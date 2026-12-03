package com.paperstation.pos.service;

import com.paperstation.pos.model.CartItem;
import com.paperstation.pos.model.Order;
import com.paperstation.pos.model.OrderItem;
import com.paperstation.pos.model.Product;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.ReadOnlyDoubleWrapper;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Estado global y reactivo del carrito de venta.
 *
 * <h2>Modelo de cálculo</h2>
 * <pre>
 *   Subtotal  = Σ (precio × cantidad)
 *   Descuento = DiscountPolicy(subtotal), acotado a [0, subtotal]
 *   Base      = Subtotal − Descuento
 *   IVA       = Base × 16 %
 *   Total     = Base + IVA
 * </pre>
 * Todo se calcula con {@link BigDecimal} a escala 2 y {@link RoundingMode#HALF_UP}; la conversión
 * a {@code double} ocurre únicamente en la capa de exposición para la UI. Los valores exactos
 * están disponibles vía {@link #totalsProperty()} / {@link #getTotals()}.
 *
 * <h2>Reactividad</h2>
 * La lista usa un <em>extractor</em> sobre {@link CartItem#quantity()}, de modo que cualquier
 * cambio de cantidad emite un evento de actualización de la lista. Un único
 * {@link ObjectBinding} de {@link CartTotals} depende de la lista y de la política de descuento;
 * todas las propiedades numéricas derivan de él, garantizando que Subtotal, Descuento, IVA y Total
 * sean siempre coherentes entre sí.
 *
 * <h2>Hilos</h2>
 * Como cualquier objeto observable de JavaFX enlazado a la UI, esta clase <strong>no es
 * thread-safe</strong>: debe usarse desde el JavaFX Application Thread
 * (usar {@code Platform.runLater} desde tareas en segundo plano).
 */
public final class CartService {

    /** Tasa de IVA general en México. */
    public static final BigDecimal IVA_RATE = new BigDecimal("0.16");

    /** Límite de seguridad por línea para evitar capturas erróneas (p. ej. escáner repetido). */
    public static final int MAX_QUANTITY_PER_ITEM = 99_999;

    private static final int SCALE = Product.MONEY_SCALE;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final DateTimeFormatter FOLIO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    // ---------------------------------------------------------------- estado

    private final ObservableList<CartItem> items =
            FXCollections.observableArrayList(item -> new Observable[]{item.quantity()});
    private final ObservableList<CartItem> readOnlyItems =
            FXCollections.unmodifiableObservableList(items);

    /** Ventas cobradas en esta sesión (la más reciente primero). */
    private final ObservableList<Order> orderHistory = FXCollections.observableArrayList();
    private final ObservableList<Order> readOnlyOrderHistory =
            FXCollections.unmodifiableObservableList(orderHistory);

    private final ReadOnlyObjectWrapper<DiscountPolicy> discountPolicy =
            new ReadOnlyObjectWrapper<>(this, "discountPolicy", DiscountPolicy.none());

    // ---------------------------------------------------------------- derivados

    private final ReadOnlyObjectWrapper<CartTotals> totals = new ReadOnlyObjectWrapper<>(this, "totals");

    private final ReadOnlyDoubleWrapper subtotal = new ReadOnlyDoubleWrapper(this, "subtotal");
    private final ReadOnlyDoubleWrapper discount = new ReadOnlyDoubleWrapper(this, "discount");
    private final ReadOnlyDoubleWrapper tax = new ReadOnlyDoubleWrapper(this, "tax");
    private final ReadOnlyDoubleWrapper total = new ReadOnlyDoubleWrapper(this, "total");

    private final ReadOnlyIntegerWrapper itemCount = new ReadOnlyIntegerWrapper(this, "itemCount");
    private final ReadOnlyBooleanWrapper empty = new ReadOnlyBooleanWrapper(this, "empty");
    private final ReadOnlyBooleanWrapper hasParkedOrder = new ReadOnlyBooleanWrapper(this, "hasParkedOrder", false);
    private final ReadOnlyIntegerWrapper currentOrderSequence = new ReadOnlyIntegerWrapper(this, "currentOrderSequence", 104);

    // ---------------------------------------------------------------- estado de orden en espera

    /** Ventas en espera (puede haber varias), en orden de llegada. */
    private final ObservableList<ParkedOrder> parkedOrders = FXCollections.observableArrayList();
    private final ObservableList<ParkedOrder> readOnlyParkedOrders =
            FXCollections.unmodifiableObservableList(parkedOrders);
    private final ReadOnlyIntegerWrapper parkedCount = new ReadOnlyIntegerWrapper(this, "parkedCount", 0);
    private int parkedSequence = 0;

    // ---------------------------------------------------------------- infraestructura

    private final Clock clock;
    private final Supplier<String> orderIdGenerator;
    private boolean updatingQuantityGuard = false;

    /**
     * Protege la invariante {@code 1 <= cantidad <= MAX} incluso si alguien escribe directamente
     * en {@link CartItem#quantity()} sin pasar por el servicio: el valor inválido se revierte.
     */
    private final ChangeListener<Number> quantityGuard = (obs, oldVal, newVal) -> {
        if (updatingQuantityGuard) {
            return;
        }
        int value = newVal.intValue();
        if (value < 1 || value > MAX_QUANTITY_PER_ITEM) {
            updatingQuantityGuard = true;
            try {
                int fallback = Math.clamp(oldVal.intValue(), 1, MAX_QUANTITY_PER_ITEM);
                ((IntegerProperty) obs).set(fallback);
            } finally {
                updatingQuantityGuard = false;
            }
        }
    };

    public CartService() {
        this(Clock.systemDefaultZone(), null);
    }

    /**
     * @param clock            reloj usado para fechar órdenes (inyectable para pruebas)
     * @param orderIdGenerator generador de folios; {@code null} para usar el predeterminado
     *                         ({@code PS-yyyyMMdd-HHmmss-NNNN})
     */
    public CartService(Clock clock, Supplier<String> orderIdGenerator) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.orderIdGenerator = orderIdGenerator != null ? orderIdGenerator : defaultOrderIdGenerator(clock);

        items.addListener(this::onItemsChanged);

        totals.bind(Bindings.createObjectBinding(this::computeTotals, items, discountPolicy));

        subtotal.bind(Bindings.createDoubleBinding(() -> {
            CartTotals t = totals.get();
            return t != null ? t.subtotal().doubleValue() : 0.0;
        }, totals));
        discount.bind(Bindings.createDoubleBinding(() -> {
            CartTotals t = totals.get();
            return t != null ? t.discount().doubleValue() : 0.0;
        }, totals));
        tax.bind(Bindings.createDoubleBinding(() -> {
            CartTotals t = totals.get();
            return t != null ? t.tax().doubleValue() : 0.0;
        }, totals));
        total.bind(Bindings.createDoubleBinding(() -> {
            CartTotals t = totals.get();
            return t != null ? t.total().doubleValue() : 0.0;
        }, totals));

        itemCount.bind(Bindings.createIntegerBinding(
                () -> items.stream().mapToInt(CartItem::getQuantity).sum(), items));
        empty.bind(Bindings.isEmpty(items));
    }

    // ================================================================ comandos

    /** Agrega una unidad del producto (o incrementa la línea existente). */
    public CartItem addProduct(Product product) {
        return addProduct(product, 1);
    }

    /**
     * Agrega {@code quantity} unidades del producto. Si ya existe una línea con el mismo
     * {@link Product#id()}, se incrementa su cantidad en lugar de duplicarla.
     *
     * @return la línea afectada
     * @throws IllegalArgumentException si la cantidad es menor a 1 o excede el máximo por línea
     */
    public CartItem addProduct(Product product, int quantity) {
        Objects.requireNonNull(product, "product");
        requireValidQuantity(quantity);

        Optional<CartItem> existing = findItem(product.id());
        if (existing.isPresent()) {
            CartItem item = existing.get();
            int newQuantity;
            try {
                newQuantity = Math.addExact(item.getQuantity(), quantity);
            } catch (ArithmeticException overflow) {
                throw new IllegalArgumentException("Cantidad fuera de rango", overflow);
            }
            requireValidQuantity(newQuantity);
            item.quantity().set(newQuantity);
            return item;
        }

        CartItem item = CartItem.of(product, quantity);
        items.add(item);
        return item;
    }

    /**
     * Elimina por completo la línea del producto.
     *
     * @return {@code true} si el producto estaba en el carrito
     */
    public boolean removeProduct(Product product) {
        Objects.requireNonNull(product, "product");
        return items.removeIf(item -> item.product().id().equals(product.id()));
    }

    /** Sobrecarga de conveniencia para la UI (filas de tabla). */
    public boolean removeProduct(CartItem item) {
        Objects.requireNonNull(item, "item");
        return removeProduct(item.product());
    }

    /**
     * Establece la cantidad absoluta de una línea. Una cantidad {@code <= 0} elimina la línea.
     *
     * @return {@code true} si el producto estaba en el carrito
     * @throws IllegalArgumentException si la cantidad excede el máximo por línea
     */
    public boolean updateQuantity(Product product, int newQuantity) {
        Objects.requireNonNull(product, "product");
        if (newQuantity <= 0) {
            return removeProduct(product);
        }
        requireValidQuantity(newQuantity);

        Optional<CartItem> existing = findItem(product.id());
        existing.ifPresent(item -> item.quantity().set(newQuantity));
        return existing.isPresent();
    }

    /** Sobrecarga de conveniencia para la UI (botones +/− de cada fila). */
    public boolean updateQuantity(CartItem item, int newQuantity) {
        Objects.requireNonNull(item, "item");
        return updateQuantity(item.product(), newQuantity);
    }

    /** Vacía el carrito y restablece el descuento. */
    public void clearCart() {
        items.clear();
        discountPolicy.set(DiscountPolicy.none());
    }

    /** Aplica una política de descuento; {@code null} equivale a {@link DiscountPolicy#none()}. */
    public void applyDiscount(DiscountPolicy policy) {
        discountPolicy.set(policy != null ? policy : DiscountPolicy.none());
    }

    public void clearDiscount() {
        applyDiscount(null);
    }

    /**
     * Pone en espera la venta actual (con su política de descuento) y vacía el carrito para poder
     * atender a otro cliente. Pueden coexistir varias ventas en espera.
     *
     * @return número de partidas puestas en espera, o {@code 0} si el carrito estaba vacío
     */
    public int parkCurrentOrder() {
        if (items.isEmpty()) {
            return 0;
        }
        List<OrderItem> snapshot = items.stream().map(OrderItem::from).toList();
        parkedSequence++;
        parkedOrders.add(new ParkedOrder(
                parkedSequence, LocalDateTime.now(clock), snapshot, discountPolicy.get(), getTotals()));
        syncParkedState();
        clearCart();
        return snapshot.size();
    }

    /**
     * Recupera una venta en espera hacia el carrito activo, restaurando también su descuento.
     * Solo es posible con el carrito vacío, para no mezclar ni perder la venta en curso.
     *
     * @return {@code true} si la venta existía y fue restaurada
     */
    public boolean restoreParkedOrder(ParkedOrder order) {
        if (order == null || !items.isEmpty() || !parkedOrders.contains(order)) {
            return false;
        }
        parkedOrders.remove(order);
        syncParkedState();

        for (OrderItem item : order.items()) {
            addProduct(item.product(), item.quantity());
        }
        applyDiscount(order.discountPolicy());
        return true;
    }

    /** Recupera la venta en espera más antigua (conveniencia). */
    public boolean restoreParkedOrder() {
        return !parkedOrders.isEmpty() && restoreParkedOrder(parkedOrders.get(0));
    }

    /**
     * Elimina definitivamente una venta en espera (el cliente ya no regresó).
     *
     * @return {@code true} si existía y fue eliminada
     */
    public boolean discardParkedOrder(ParkedOrder order) {
        boolean removed = parkedOrders.remove(order);
        if (removed) {
            syncParkedState();
        }
        return removed;
    }

    private void syncParkedState() {
        parkedCount.set(parkedOrders.size());
        hasParkedOrder.set(!parkedOrders.isEmpty());
    }

    /**
     * Confirma la venta: congela las líneas y los totales exactos en un {@link Order} inmutable,
     * incrementa la secuencia de orden y vacía el carrito.
     *
     * @throws IllegalStateException si el carrito está vacío
     */
    public Order checkout(String cashierName) {
        if (items.isEmpty()) {
            throw new IllegalStateException("No se puede cobrar un carrito vacío");
        }
        CartTotals frozenTotals = getTotals();
        List<OrderItem> snapshot = items.stream().map(OrderItem::from).toList();
        Order order = new Order(orderIdGenerator.get(), cashierName, LocalDateTime.now(clock), snapshot, frozenTotals);
        clearCart();
        currentOrderSequence.set(currentOrderSequence.get() + 1);
        orderHistory.add(0, order);
        return order;
    }

    // ================================================================ consultas

    /** Vista observable de <strong>solo lectura</strong> del carrito (enlazable a un TableView). */
    /** Historial de ventas cobradas en esta sesión, la más reciente primero (lista de solo lectura). */
    public ObservableList<Order> getOrderHistory() {
        return readOnlyOrderHistory;
    }

    /**
     * Carga ventas guardadas anteriormente (la más reciente primero) al arrancar la app.
     * No toca el carrito ni la secuencia de órdenes.
     */
    public void loadHistory(List<Order> previousOrders) {
        Objects.requireNonNull(previousOrders, "previousOrders");
        orderHistory.addAll(previousOrders);
    }

    public ObservableList<CartItem> getItems() {
        return readOnlyItems;
    }

    public Optional<CartItem> findItem(String productId) {
        Objects.requireNonNull(productId, "productId");
        return items.stream()
                .filter(item -> item.product().id().equals(productId))
                .findFirst();
    }

    /** Totales exactos actuales. */
    public CartTotals getTotals() {
        return totals.get();
    }

    public ReadOnlyObjectProperty<CartTotals> totalsProperty() {
        return totals.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<DiscountPolicy> discountPolicyProperty() {
        return discountPolicy.getReadOnlyProperty();
    }

    public ReadOnlyDoubleProperty subtotalProperty() {
        return subtotal.getReadOnlyProperty();
    }

    public ReadOnlyDoubleProperty discountProperty() {
        return discount.getReadOnlyProperty();
    }

    public ReadOnlyDoubleProperty taxProperty() {
        return tax.getReadOnlyProperty();
    }

    public ReadOnlyDoubleProperty totalProperty() {
        return total.getReadOnlyProperty();
    }

    /** Total de unidades (suma de cantidades), no de líneas. */
    public ReadOnlyIntegerProperty itemCountProperty() {
        return itemCount.getReadOnlyProperty();
    }

    public ReadOnlyBooleanProperty emptyProperty() {
        return empty.getReadOnlyProperty();
    }

    /** Ventas en espera, en orden de llegada (lista de solo lectura). */
    public ObservableList<ParkedOrder> getParkedOrders() {
        return readOnlyParkedOrders;
    }

    public ReadOnlyIntegerProperty parkedCountProperty() {
        return parkedCount.getReadOnlyProperty();
    }

    public int getParkedCount() { return parkedCount.get(); }

    public ReadOnlyBooleanProperty hasParkedOrderProperty() {
        return hasParkedOrder.getReadOnlyProperty();
    }

    public ReadOnlyIntegerProperty currentOrderSequenceProperty() {
        return currentOrderSequence.getReadOnlyProperty();
    }

    public double getSubtotal() { return subtotal.get(); }
    public double getDiscount() { return discount.get(); }
    public double getTax() { return tax.get(); }
    public double getTotal() { return total.get(); }
    public int getItemCount() { return itemCount.get(); }
    public int getLineCount() { return items.size(); }
    public boolean isEmpty() { return empty.get(); }
    public boolean hasParkedOrder() { return hasParkedOrder.get(); }
    public int getCurrentOrderSequence() { return currentOrderSequence.get(); }

    // ================================================================ internos

    private CartTotals computeTotals() {
        BigDecimal sub = items.stream()
                .filter(item -> item.getQuantity() >= 1) // ignora un valor inválido transitorio antes de que quantityGuard lo revierta
                .map(CartItem::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(SCALE, ROUNDING);

        BigDecimal disc = sanitizeDiscount(sub);
        BigDecimal base = sub.subtract(disc);
        BigDecimal iva = base.multiply(IVA_RATE).setScale(SCALE, ROUNDING);
        BigDecimal tot = base.add(iva).setScale(SCALE, ROUNDING);

        return new CartTotals(sub, disc, iva, tot);
    }

    /** Acota el descuento de la política a {@code [0, subtotal]} y lo normaliza a escala 2. */
    private BigDecimal sanitizeDiscount(BigDecimal sub) {
        DiscountPolicy policy = discountPolicy.get();
        BigDecimal raw = policy == null ? null : policy.discountFor(sub, readOnlyItems);
        if (raw == null || raw.signum() <= 0) {
            return BigDecimal.ZERO.setScale(SCALE);
        }
        return raw.min(sub).setScale(SCALE, ROUNDING);
    }

    private void onItemsChanged(ListChangeListener.Change<? extends CartItem> change) {
        while (change.next()) {
            if (change.wasRemoved()) {
                change.getRemoved().forEach(item -> item.quantity().removeListener(quantityGuard));
            }
            if (change.wasAdded()) {
                change.getAddedSubList().forEach(item -> item.quantity().addListener(quantityGuard));
            }
        }
    }

    private static void requireValidQuantity(int quantity) {
        if (quantity < 1) {
            throw new IllegalArgumentException("La cantidad debe ser al menos 1: " + quantity);
        }
        if (quantity > MAX_QUANTITY_PER_ITEM) {
            throw new IllegalArgumentException(
                    "La cantidad excede el máximo permitido (" + MAX_QUANTITY_PER_ITEM + "): " + quantity);
        }
    }

    private static Supplier<String> defaultOrderIdGenerator(Clock clock) {
        AtomicLong sequence = new AtomicLong();
        return () -> "PS-%s-%04d".formatted(
                LocalDateTime.now(clock).format(FOLIO_FORMAT), sequence.incrementAndGet());
    }
}