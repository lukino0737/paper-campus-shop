package cn.zhijian.shop.order;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class OrderQueries {
    private static final String DETAILS = """
            SELECT o.id, o.status, o.recipient, o.phone, o.address, o.total, o.created_at, c.email, s.shipped_at
            FROM shop_orders o
            JOIN customers c ON c.id = o.customer_id
            LEFT JOIN order_shipments s ON s.order_id = o.id
            WHERE o.id = ?
            """;

    private final JdbcClient db;

    public OrderQueries(JdbcClient db) {
        this.db = db;
    }

    public record Order(long id, String status, String recipient, String phone, String address,
                        BigDecimal total, LocalDateTime createdAt, String email, LocalDateTime shippedAt) {}
    public record Line(long productId, String productName, BigDecimal unitPrice, int quantity) {}

    public Order forCustomer(String email, long id) {
        return find(db.sql(DETAILS + " AND c.email = ?").params(id, email));
    }

    public Order forPayment(String email, long id) {
        return find(db.sql(DETAILS + " AND c.email = ? FOR UPDATE").params(id, email));
    }

    public Order forAdmin(long id) {
        return find(db.sql(DETAILS).param(id));
    }

    private Order find(JdbcClient.StatementSpec query) {
        return query.query(Order.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public List<Line> lines(Order order) {
        return db.sql("""
                SELECT product_id, product_name, unit_price, quantity FROM order_items
                WHERE order_id = ? ORDER BY product_id DESC
                """).param(order.id()).query(Line.class).list();
    }
}
