package cn.zhijian.shop.admin;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import cn.zhijian.shop.order.OrderQueries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.stereotype.Service;

@Service
class ShipmentEmailService {
    private static final Logger log = LoggerFactory.getLogger(ShipmentEmailService.class);
    private static final DateTimeFormatter SHIPPED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int STALE_MINUTES = 5;

    private final JdbcClient db;
    private final OrderQueries orders;
    private final ObjectProvider<MailSender> senders;
    private final String from;

    ShipmentEmailService(JdbcClient db, OrderQueries orders, ObjectProvider<MailSender> senders,
                         @Value("${shop.mail.from}") String from) {
        this.db = db;
        this.orders = orders;
        this.senders = senders;
        this.from = from;
    }

    public record Delivery(String status, int attempts, LocalDateTime startedAt, LocalDateTime sentAt) {
        public boolean stalled() {
            return status.equals("SENDING") && startedAt.isBefore(LocalDateTime.now().minusMinutes(STALE_MINUTES));
        }

        public boolean retryable() {
            return status.equals("FAILED") || status.equals("PENDING") || stalled();
        }
    }

    Delivery delivery(long orderId) {
        return db.sql("SELECT status, attempts, started_at, sent_at FROM shipment_emails WHERE order_id = ?")
                .param(orderId).query(Delivery.class).optional().orElse(null);
    }

    // Claim a single attempt after the shipment commits. SMTP runs without holding database locks.
    void send(long orderId, int previousAttempts) {
        LocalDateTime now = LocalDateTime.now();
        int claimed = db.sql("""
                UPDATE shipment_emails SET status = 'SENDING', attempts = attempts + 1, started_at = ?
                WHERE order_id = ? AND attempts = ?
                  AND (status IN ('PENDING', 'FAILED') OR (status = 'SENDING' AND started_at < ?))
                """).params(now, orderId, previousAttempts, now.minusMinutes(STALE_MINUTES)).update();
        if (claimed == 0) {
            return;
        }

        MailSender sender = senders.getIfAvailable();
        if (sender == null || from.isBlank()) {
            log.warn("Shipment email for order {} requires SMTP host and sender configuration", orderId);
            failed(orderId, previousAttempts + 1);
            return;
        }
        try {
            sender.send(message(orders.forAdmin(orderId)));
        } catch (MailException error) {
            log.warn("Shipment email for order {} failed: {}", orderId, error.getClass().getSimpleName());
            failed(orderId, previousAttempts + 1);
            return;
        }
        db.sql("""
                UPDATE shipment_emails SET status = 'SENT', sent_at = CURRENT_TIMESTAMP
                WHERE order_id = ? AND attempts = ?
                """).params(orderId, previousAttempts + 1).update();
    }

    private void failed(long orderId, int attempt) {
        db.sql("UPDATE shipment_emails SET status = 'FAILED' WHERE order_id = ? AND attempts = ?")
                .params(orderId, attempt).update();
    }

    private SimpleMailMessage message(OrderQueries.Order order) {
        StringBuilder body = new StringBuilder("您好，您的订单 #").append(order.id())
                .append(" 已于 ").append(SHIPPED_AT.format(order.shippedAt())).append(" 发货。\n\n商品明细\n");
        for (var line : orders.lines(order)) {
            body.append(line.productName()).append(" × ").append(line.quantity())
                    .append(" 件，单价 ¥").append(line.unitPrice().toPlainString()).append('\n');
        }
        body.append("\n已付合计 ¥").append(order.total().toPlainString())
                .append("\n\n您可以登录纸间，在「我的订单」中查看详情。\n\n纸间校园文创商店");
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(order.email());
        mail.setSubject("纸间校园文创商店 · 订单 #" + order.id() + " 已发货");
        mail.setText(body.toString());
        return mail;
    }
}
