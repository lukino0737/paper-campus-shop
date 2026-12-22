package cn.zhijian.shop.admin;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import cn.zhijian.shop.order.OrderQueries;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AdminOrderService {
    private final JdbcClient db;
    private final OrderQueries orders;

    AdminOrderService(JdbcClient db, OrderQueries orders) {
        this.db = db;
        this.orders = orders;
    }

    public enum Status {
        PENDING_PAYMENT("待付款"), PENDING_SHIPMENT("待发货"), SHIPPED("已发货");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public record Summary(long id, String email, LocalDateTime createdAt, BigDecimal total, Status status) {}

    List<Summary> list(Status status) {
        String query = """
                SELECT o.id, c.email, o.created_at, o.total, o.status
                FROM shop_orders o JOIN customers c ON c.id = o.customer_id
                """;
        String sort = " ORDER BY o.created_at DESC, o.id DESC";
        var statement = status == null ? db.sql(query + sort)
                : db.sql(query + " WHERE o.status = ?" + sort).param(status.name());
        return statement.query(Summary.class).list();
    }

    @Transactional
    public String ship(long id) {
        int changed = db.sql("""
                UPDATE shop_orders SET status = 'SHIPPED'
                WHERE id = ? AND status = 'PENDING_SHIPMENT'
                  AND EXISTS (SELECT 1 FROM order_payments WHERE order_id = ?)
                """).params(id, id).update();
        if (changed == 0) {
            return "SHIPPED".equals(orders.forAdmin(id).status())
                    ? "该订单已发货，无需重复操作。" : "请先确认订单已付款。";
        }
        db.sql("INSERT INTO order_shipments (order_id) VALUES (?)").param(id).update();
        db.sql("INSERT INTO shipment_emails (order_id) VALUES (?)").param(id).update();
        return "已确认发货。";
    }
}
