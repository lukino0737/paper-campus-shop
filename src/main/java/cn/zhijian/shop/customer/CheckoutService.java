package cn.zhijian.shop.customer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class CheckoutService {
    private final JdbcClient db;
    private final CartService cart;

    CheckoutService(JdbcClient db, CartService cart) {
        this.db = db;
        this.cart = cart;
    }

    public record Preview(List<CartService.Item> items, BigDecimal total, String fingerprint) {}
    public record Order(long id, String status, String recipient, String phone, String address,
                        BigDecimal total, LocalDateTime createdAt) {}
    public record OrderSummary(long id, String status, LocalDateTime createdAt, BigDecimal total,
                               String productName, int productCount, long quantity) {}
    public record Line(long productId, String productName, BigDecimal unitPrice, int quantity) {}
    static class CartChanged extends RuntimeException {}

    Preview preview(String email) {
        return summarize(cart.items(email));
    }

    private Preview summarize(List<CartService.Item> cartItems) {
        var items = cartItems.stream().filter(CartService.Item::available).toList();
        var total = BigDecimal.ZERO.setScale(2);
        // Include exactly what the buyer confirms. A stock change only matters if the line becomes unavailable.
        var contents = new StringBuilder();
        for (var item : items) {
            total = total.add(item.subtotal());
            contents.append(item.productId()).append('/').append(item.quantity()).append('/')
                    .append(item.price().toPlainString()).append('/').append(item.name().length())
                    .append(':').append(item.name()).append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(contents.toString().getBytes(StandardCharsets.UTF_8));
            return new Preview(items, total, HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Transactional
    public long place(String email, UUID checkoutKey, String fingerprint, Shipping shipping) {
        long owner = cart.lockCart(email);
        var lookup = db.sql("SELECT id FROM shop_orders WHERE customer_id = ? AND checkout_key = ?")
                .params(owner, checkoutKey.toString());
        var existing = lookup.query(Long.class).optional();
        if (existing.isPresent()) {
            return existing.get();
        }
        Preview current = summarize(cart.lockedItems(email));
        if (current.items().isEmpty() || !current.fingerprint().equals(fingerprint)) {
            throw new CartChanged();
        }
        db.sql("""
                INSERT INTO shop_orders (customer_id, checkout_key, recipient, phone, address, total)
                VALUES (?, ?, ?, ?, ?, ?)
                """).params(owner, checkoutKey.toString(), shipping.recipient(), shipping.phone(),
                        shipping.address(), current.total()).update();
        long orderId = lookup.query(Long.class).single();
        for (var item : current.items()) {
            db.sql("""
                    INSERT INTO order_items (order_id, product_id, product_name, unit_price, quantity)
                    VALUES (?, ?, ?, ?, ?)
                    """).params(orderId, item.productId(), item.name(), item.price(), item.quantity()).update();
            db.sql("DELETE FROM cart_items WHERE customer_id = ? AND product_id = ?")
                    .params(owner, item.productId()).update();
        }
        return orderId;
    }

    List<OrderSummary> history(String email) {
        return db.sql("""
                SELECT o.id, o.status, o.created_at, o.total, MIN(i.product_name) AS product_name,
                       COUNT(*) AS product_count, SUM(i.quantity) AS quantity
                FROM shop_orders o
                JOIN customers c ON c.id = o.customer_id
                JOIN order_items i ON i.order_id = o.id
                WHERE c.email = ?
                GROUP BY o.id, o.status, o.created_at, o.total
                ORDER BY o.created_at DESC, o.id DESC
                """).param(email).query(OrderSummary.class).list();
    }

    private static final String OWNED_ORDER = """
                SELECT o.id, o.status, o.recipient, o.phone, o.address, o.total, o.created_at
                FROM shop_orders o
                JOIN customers c ON c.id = o.customer_id WHERE o.id = ? AND c.email = ?
                """;

    Order order(String email, long id) {
        return findOrder(OWNED_ORDER, email, id);
    }

    private Order findOrder(String sql, String email, long id) {
        return db.sql(sql).params(id, email).query(Order.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    List<Line> lines(Order order) {
        return db.sql("""
                SELECT product_id, product_name, unit_price, quantity FROM order_items
                WHERE order_id = ? ORDER BY product_id DESC
                """)
                .param(order.id()).query(Line.class).list();
    }

    enum PaymentOutcome { SUCCESS, FAILURE }

    static class UnavailableItem extends RuntimeException {
        UnavailableItem(String productName) {
            super("「" + productName + "」库存不足或已下架，订单仍待付款。");
        }
    }

    @Transactional
    public void pay(String email, long id, PaymentOutcome outcome) {
        // A second submission waits for the first transaction and observes its final status.
        Order order = findOrder(OWNED_ORDER + " FOR UPDATE", email, id);
        if (!"PENDING_PAYMENT".equals(order.status()) || outcome == PaymentOutcome.FAILURE) {
            return;
        }
        for (Line line : lines(order)) {
            int changed = db.sql("""
                    UPDATE products SET stock = stock - ?, version = version + 1
                    WHERE id = ? AND on_sale = TRUE AND deleted = FALSE AND stock >= ?
                    """).params(line.quantity(), line.productId(), line.quantity()).update();
            if (changed == 0) {
                throw new UnavailableItem(line.productName());
            }
        }
        db.sql("INSERT INTO order_payments (order_id) VALUES (?)").param(id).update();
        db.sql("UPDATE shop_orders SET status = 'PENDING_SHIPMENT' WHERE id = ?").param(id).update();
    }
}
