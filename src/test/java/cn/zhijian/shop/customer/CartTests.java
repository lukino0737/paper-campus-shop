package cn.zhijian.shop.customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:cart;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class CartTests {
    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    MockMvc mvc;
    private String item;

    @BeforeEach
    void setUp() {
        db.sql("DELETE FROM customers").update();
        db.sql("DELETE FROM products").update();
        db.sql("INSERT INTO customers (email,password_hash) VALUES ('alice','unused'),('bob','unused')").update();
        db.sql("INSERT INTO products (name,price,stock,on_sale) VALUES ('明信片', 8.90, 3, TRUE)").update();
        item = "/cart/" + db.sql("SELECT id FROM products").query(Long.class).single();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private MockHttpServletRequestBuilder change(String action, String buyer) {
        return post(item + "/" + action).with(user(buyer)).with(csrf());
    }

    @Test
    void managesQuantitiesWithinEachCustomersCart() throws Exception {
        mvc.perform(change("add", "alice")).andExpect(redirectedUrl("/cart"));
        mvc.perform(change("add", "alice")).andExpect(redirectedUrl("/cart"));
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("合计 ¥17.80")));
        mvc.perform(change("quantity", "alice").param("quantity", "3")).andExpect(redirectedUrl("/cart"));
        mvc.perform(change("quantity", "bob").param("quantity", "1")).andExpect(redirectedUrl("/cart"));
        mvc.perform(change("remove", "bob")).andExpect(redirectedUrl("/cart"));
        mvc.perform(get("/cart").with(user("bob"))).andExpect(content().string(containsString("购物车里还没有商品")));
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("合计 ¥26.70")));
        mvc.perform(change("remove", "alice")).andExpect(redirectedUrl("/cart"));
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("合计 ¥0.00")));
    }

    @Test
    void reflectsCurrentPricesStockAndDelisting() throws Exception {
        mvc.perform(change("add", "alice"));
        mvc.perform(change("quantity", "alice").param("quantity", "3"));
        db.sql("UPDATE products SET stock=2, price=7.25").update();
        mvc.perform(change("add", "alice"));
        mvc.perform(change("quantity", "alice").param("quantity", "4"));
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("库存剩余 2 件")))
                .andExpect(content().string(containsString("数量 3"))).andExpect(content().string(containsString("合计 ¥0.00")));
        mvc.perform(change("quantity", "alice").param("quantity", "2"));
        mvc.perform(change("quantity", "alice").param("quantity", "0"));
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("合计 ¥14.50")));
        db.sql("UPDATE products SET on_sale=FALSE, deleted=TRUE").update();
        mvc.perform(change("add", "bob"));
        mvc.perform(get("/cart").with(user("bob"))).andExpect(content().string(not(containsString("明信片"))));
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("商品已下架")))
                .andExpect(content().string(containsString("合计 ¥0.00")));
        mvc.perform(change("remove", "alice")).andExpect(redirectedUrl("/cart"));
    }

    @Test
    void requiresLoginAndCsrf() throws Exception {
        mvc.perform(get("/cart")).andExpect(status().is3xxRedirection());
        mvc.perform(post(item + "/add").with(user("alice"))).andExpect(status().isForbidden());
        mvc.perform(get("/cart").with(user("alice"))).andExpect(content().string(containsString("合计 ¥0.00")));
    }
}
