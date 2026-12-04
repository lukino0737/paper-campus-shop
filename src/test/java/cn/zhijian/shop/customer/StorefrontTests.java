package cn.zhijian.shop.customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:storefront;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class StorefrontTests {
    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        db.sql("DELETE FROM products").update();
    }

    private void insert(String name, int stock, boolean onSale, boolean deleted) {
        db.sql("INSERT INTO products (name, price, stock, on_sale, deleted) VALUES (?, 12.50, ?, ?, ?)")
                .params(name, stock, onSale, deleted).update();
    }

    @Test
    void guestSeesOnlyListedProductsWithPriceAndAvailability() throws Exception {
        insert("校园明信片", 12, true, false);
        insert("纪念徽章", 0, true, false);
        insert("旧款明信片", 7, false, false);
        insert("归档款", 3, true, true);
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("校园明信片")))
                .andExpect(content().string(containsString("¥12.50")))
                .andExpect(content().string(containsString("库存 12 件")))
                .andExpect(content().string(containsString("暂时缺货")))
                .andExpect(content().string(not(containsString("旧款明信片"))))
                .andExpect(content().string(not(containsString("归档款"))))
                .andExpect(content().string(containsString("href=\"/login\"")));
    }

    @Test
    void searchMatchesLiteralSubstringAndReflectsCurrentListings() throws Exception {
        insert("Paper 100%_明信片", 2, true, false);
        insert("明信片套装", 3, true, false);
        for (String query : new String[] {" paper ", "%", "_"}) {
            mvc.perform(get("/").param("q", query).with(user("reader")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Paper 100%_明信片")))
                    .andExpect(content().string(not(containsString("明信片套装"))))
                    .andExpect(content().string(containsString("href=\"/account\"")));
        }
        db.sql("UPDATE products SET on_sale = FALSE WHERE name = '明信片套装'").update();
        mvc.perform(get("/").param("q", "明信")).andExpect(content().string(containsString("找到 1 件商品")))
                .andExpect(content().string(not(containsString("明信片套装"))));
    }

    @Test
    void distinguishesEmptyStoreFromUnmatchedSearch() throws Exception {
        mvc.perform(get("/").param("q", "  ")).andExpect(content().string(containsString("目前没有在售商品")));
        insert("明信片", 9, true, false);
        mvc.perform(get("/").param("q", "帆布包")).andExpect(content().string(containsString("没有找到匹配的商品")))
                .andExpect(content().string(containsString("清除搜索")));
    }
}
