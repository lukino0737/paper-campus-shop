package cn.zhijian.shop.customer;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CartService {
    private final JdbcClient db;

    CartService(JdbcClient db) {
        this.db = db;
    }

    public record Item(long productId, String name, BigDecimal price, int stock, boolean listed, int quantity) {
        public boolean available() {
            return listed && quantity <= stock;
        }

        public BigDecimal subtotal() {
            return price.multiply(BigDecimal.valueOf(quantity));
        }
    }

    private static final String CART_ITEMS = """
                SELECT p.id AS product_id, p.name, p.price, p.stock,
                       (p.on_sale AND NOT p.deleted) AS listed, i.quantity
                FROM cart_items i JOIN products p ON p.id = i.product_id
                JOIN customers c ON c.id = i.customer_id
                WHERE c.email = ? ORDER BY p.id DESC
                """;

    List<Item> items(String email) {
        return db.sql(CART_ITEMS).param(email).query(Item.class).list();
    }

    List<Item> lockedItems(String email) {
        return db.sql(CART_ITEMS + " FOR UPDATE").param(email).query(Item.class).list();
    }

    // Serialize changes to a customer's cart, including the first insert for a product.
    long lockCart(String email) {
        return db.sql("SELECT id FROM customers WHERE email = ? FOR UPDATE")
                .param(email).query(Long.class).single();
    }

    private int availableStock(long productId) {
        return db.sql("SELECT stock FROM products WHERE id = ? AND on_sale AND NOT deleted FOR UPDATE")
                .param(productId).query(Integer.class).optional().orElse(0);
    }

    @Transactional
    public String add(String email, long productId) {
        long customerId = lockCart(email);
        int stock = availableStock(productId);
        int quantity = db.sql("SELECT quantity FROM cart_items WHERE customer_id = ? AND product_id = ?")
                .params(customerId, productId).query(Integer.class).optional().orElse(0);
        if (stock <= quantity) {
            return "商品已下架或可用库存不足，无法继续添加。";
        }
        if (quantity == 0) {
            db.sql("INSERT INTO cart_items (customer_id, product_id, quantity) VALUES (?, ?, 1)")
                    .params(customerId, productId).update();
        } else {
            db.sql("UPDATE cart_items SET quantity = quantity + 1 WHERE customer_id = ? AND product_id = ?")
                    .params(customerId, productId).update();
        }
        return "已加入购物车。";
    }

    @Transactional
    public String update(String email, long productId, int quantity) {
        long customerId = lockCart(email);
        if (quantity < 1 || quantity > availableStock(productId)) {
            return "请根据当前可用库存填写正整数数量。";
        }
        int rows = db.sql("UPDATE cart_items SET quantity = ? WHERE customer_id = ? AND product_id = ?")
                .params(quantity, customerId, productId).update();
        return rows == 0 ? "购物车中没有这件商品。" : "数量已保存。";
    }

    @Transactional
    public void remove(String email, long productId) {
        db.sql("DELETE FROM cart_items WHERE customer_id = ? AND product_id = ?")
                .params(lockCart(email), productId).update();
    }
}
