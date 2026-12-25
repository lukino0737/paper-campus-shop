package cn.zhijian.shop.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class SalesReportService {
    private final JdbcClient db;

    SalesReportService(JdbcClient db) {
        this.db = db;
    }

    public record Day(LocalDate saleDate, long orders, BigDecimal revenue) {}
    public record Product(long productId, String productName, long units, BigDecimal revenue) {}
    public record Report(BigDecimal revenue, long orders, long units, BigDecimal average,
                         BigDecimal peak, List<Day> days, List<Product> products) {}

    @Transactional(readOnly = true)
    public Report report(LocalDate start, LocalDate end) {
        var params = new HashMap<String, LocalDateTime>();
        String filter = " WHERE 1 = 1";
        if (start != null) {
            filter += " AND p.paid_at >= :start";
            params.put("start", start.atStartOfDay());
        }
        if (end != null) {
            filter += " AND p.paid_at < :until";
            params.put("until", end.plusDays(1).atStartOfDay());
        }

        // Keep order totals separate from line items so a basket counts only once.
        var days = db.sql("""
                SELECT CAST(p.paid_at AS DATE) AS sale_date, COUNT(*) AS orders, SUM(o.total) AS revenue
                FROM order_payments p JOIN shop_orders o ON o.id = p.order_id
                %s
                GROUP BY CAST(p.paid_at AS DATE) ORDER BY sale_date DESC
                """.formatted(filter)).params(params).query(Day.class).list();
        var products = db.sql("""
                SELECT product_id, MAX(CASE WHEN recency = 1 THEN product_name END) AS product_name,
                       SUM(quantity) AS units, SUM(unit_price * quantity) AS revenue
                FROM (
                    SELECT i.*, ROW_NUMBER() OVER (
                        PARTITION BY i.product_id ORDER BY p.paid_at DESC, p.order_id DESC
                    ) AS recency
                    FROM order_payments p JOIN order_items i ON i.order_id = p.order_id
                    %s
                ) sales
                GROUP BY product_id ORDER BY revenue DESC, units DESC, product_id
                """.formatted(filter)).params(params).query(Product.class).list();

        long orders = days.stream().mapToLong(Day::orders).sum();
        long units = products.stream().mapToLong(Product::units).sum();
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        BigDecimal revenue = days.stream().map(Day::revenue).reduce(zero, BigDecimal::add);
        BigDecimal peak = days.stream().map(Day::revenue).max(BigDecimal::compareTo).orElse(zero);
        BigDecimal average = orders == 0 ? zero : revenue.divide(BigDecimal.valueOf(orders), 2, RoundingMode.HALF_UP);
        return new Report(revenue, orders, units, average, peak, days, products);
    }
}
