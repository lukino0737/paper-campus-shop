package cn.zhijian.shop.customer;

import java.math.BigDecimal;
import java.security.Principal;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class StorefrontController {
    private final JdbcClient db;

    StorefrontController(JdbcClient db) {
        this.db = db;
    }

    public record Listing(long id, String name, BigDecimal price, int stock) {}

    @GetMapping("/")
    String browse(@RequestParam(defaultValue = "") String q, Principal principal, Model model) {
        String keyword = q.strip();
        var products = db.sql("""
                SELECT id, name, price, stock FROM products
                WHERE on_sale = TRUE AND deleted = FALSE AND LOCATE(LOWER(?), LOWER(name)) > 0
                ORDER BY id DESC
                """).param(keyword).query(Listing.class).list();
        model.addAttribute("products", products);
        model.addAttribute("keyword", keyword);
        model.addAttribute("signedIn", principal != null);
        return "shop";
    }
}
