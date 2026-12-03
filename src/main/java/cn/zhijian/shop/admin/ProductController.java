package cn.zhijian.shop.admin;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/products")
class ProductController {
    private final JdbcClient db;

    ProductController(JdbcClient db) {
        this.db = db;
    }

    public record Product(long id, String name, BigDecimal price, int stock, boolean onSale, long version) {}

    public record ProductForm(String name, String price, String stock, Boolean onSale) {
        public ProductForm {
            name = name == null ? "" : name.strip();
            price = price == null ? "" : price.strip();
            stock = stock == null ? "" : stock.strip();
            onSale = Boolean.TRUE.equals(onSale);
        }

        Map<String, String> errors() {
            Map<String, String> errors = new LinkedHashMap<>();
            if (name.isBlank() || name.codePointCount(0, name.length()) > 120) {
                errors.put("name", "商品名称须为 1 至 120 个字符。");
            }
            if (!price.matches("[0-9]{1,8}(\\.[0-9]{1,2})?") || new BigDecimal(price).signum() == 0) {
                errors.put("price", "请输入大于 0 且不超过 99999999.99 的金额，最多两位小数。");
            }
            if (!stock.matches("[0-9]{1,9}")) {
                errors.put("stock", "库存须为 0 至 999999999 的整数。");
            }
            return errors;
        }
    }

    @GetMapping
    String list(Model model) {
        model.addAttribute("products", db.sql("""
                SELECT id, name, price, stock, on_sale, version FROM products
                WHERE deleted = FALSE ORDER BY id DESC
                """).query(Product.class).list());
        return "products";
    }

    @GetMapping("/new")
    String newProduct(Model model) {
        return form(model, null, null, new ProductForm("", "", "0", true), Map.of());
    }

    @GetMapping("/{id}/edit")
    String edit(@PathVariable long id, Model model) {
        Product product = findProduct(id);
        return form(model, id, product.version(), new ProductForm(product.name(), product.price().toPlainString(),
                Integer.toString(product.stock()), product.onSale()), Map.of());
    }

    @PostMapping
    String create(@ModelAttribute ProductForm input, Model model, RedirectAttributes redirect) {
        var errors = input.errors();
        if (!errors.isEmpty()) {
            return form(model, null, null, input, errors);
        }
        db.sql("INSERT INTO products (name, price, stock, on_sale) VALUES (?, ?, ?, ?)")
                .params(input.name(), new BigDecimal(input.price()), Integer.parseInt(input.stock()), input.onSale())
                .update();
        redirect.addFlashAttribute("notice", "商品已新增。");
        return "redirect:/admin/products";
    }

    @PostMapping("/{id}")
    String update(@PathVariable long id, @RequestParam long version, @ModelAttribute ProductForm input,
                  Model model, RedirectAttributes redirect) {
        var errors = input.errors();
        if (!errors.isEmpty()) {
            return form(model, id, version, input, errors);
        }
        int updated = db.sql("""
                UPDATE products SET name = ?, price = ?, stock = ?, on_sale = ?, version = version + 1
                WHERE id = ? AND version = ? AND deleted = FALSE
                """).params(input.name(), new BigDecimal(input.price()), Integer.parseInt(input.stock()),
                        input.onSale(), id, version).update();
        return finish(id, updated, "商品已保存。", redirect);
    }

    @PostMapping("/{id}/delete")
    String delete(@PathVariable long id, @RequestParam long version, RedirectAttributes redirect) {
        int updated = db.sql("""
                UPDATE products SET deleted = TRUE, on_sale = FALSE, version = version + 1
                WHERE id = ? AND version = ? AND deleted = FALSE
                """).params(id, version).update();
        return finish(id, updated, "商品已从目录移除。", redirect);
    }

    private String finish(long id, int updated, String notice, RedirectAttributes redirect) {
        if (updated == 0) {
            findProduct(id);
            redirect.addFlashAttribute("warning", "商品已被其他操作更新，请核对最新内容后重试。");
            return "redirect:/admin/products/" + id + "/edit";
        }
        redirect.addFlashAttribute("notice", notice);
        return "redirect:/admin/products";
    }

    private Product findProduct(long id) {
        return db.sql("SELECT id, name, price, stock, on_sale, version FROM products WHERE id = ? AND deleted = FALSE")
                .param(id).query(Product.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private String form(Model model, Long id, Long version, ProductForm input, Map<String, String> errors) {
        model.addAttribute("id", id);
        model.addAttribute("version", version);
        model.addAttribute("input", input);
        model.addAttribute("errors", errors);
        return "product-form";
    }
}
