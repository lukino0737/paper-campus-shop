package cn.zhijian.shop.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:catalog;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class ProductControllerTests {
    private static final String PATH = "/admin/products";
    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        db.sql("DELETE FROM products").update();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private MockHttpServletRequestBuilder save(String path, String name, String price, String stock) {
        return post(path).with(user("admin").roles("ADMIN")).with(csrf())
                .param("name", name).param("price", price).param("stock", stock);
    }

    private long create() throws Exception {
        mvc.perform(save(PATH, "校园明信片", "8.90", "15").param("onSale", "true"))
                .andExpect(redirectedUrl(PATH));
        return db.sql("SELECT id FROM products").query(Long.class).single();
    }

    @Test
    void managesProductThroughItsLifecycle() throws Exception {
        var admin = user("admin").roles("ADMIN");
        mvc.perform(get(PATH + "/new").with(admin)).andExpect(content().string(containsString("新增商品")));
        long id = create();
        String item = PATH + "/" + id;
        mvc.perform(get(item + "/edit").with(admin)).andExpect(content().string(containsString("8.90")));
        mvc.perform(save(item, "校园明信片套装", "12.50", "0").param("version", "0"))
                .andExpect(redirectedUrl(PATH));
        mvc.perform(get(PATH).with(admin)).andExpect(content().string(containsString("已下架")))
                .andExpect(content().string(containsString("12.50")));
        assertThat(db.sql("SELECT stock FROM products WHERE id=?").param(id).query(Integer.class).single()).isZero();
        mvc.perform(save(item, "校园明信片套装", "12.50", "4").param("version", "1").param("onSale", "true"))
                .andExpect(redirectedUrl(PATH));
        mvc.perform(get(PATH).with(admin)).andExpect(content().string(containsString("在售")));
        mvc.perform(post(item + "/delete").with(admin).with(csrf()).param("version", "2"))
                .andExpect(redirectedUrl(PATH));
        mvc.perform(get(PATH).with(admin)).andExpect(content().string(not(containsString("校园明信片套装"))));
        mvc.perform(get(item + "/edit").with(admin)).andExpect(status().isNotFound());
        assertThat(db.sql("SELECT COUNT(*) FROM products WHERE id=? AND deleted AND NOT on_sale")
                .param(id).query(Integer.class).single()).isOne();
    }

    @Test
    void invalidInputLeavesDatabaseUntouched() throws Exception {
        mvc.perform(save(PATH, "  ", "2.123", "-1")).andExpect(view().name("product-form"))
                .andExpect(content().string(containsString("商品名称须为")))
                .andExpect(content().string(containsString("最多两位小数")))
                .andExpect(content().string(containsString("库存须为")));
        assertThat(db.sql("SELECT COUNT(*) FROM products").query(Integer.class).single()).isZero();
    }

    @Test
    void staleEditAndDeleteCannotOverwriteLatestChange() throws Exception {
        String item = PATH + "/" + create();
        mvc.perform(save(item, "新名称", "10.00", "7").param("version", "0")).andExpect(redirectedUrl(PATH));
        mvc.perform(save(item, "旧名称", "5", "1").param("version", "0"))
                .andExpect(redirectedUrl(item + "/edit")).andExpect(flash().attributeExists("warning"));
        mvc.perform(post(item + "/delete").with(user("admin").roles("ADMIN")).with(csrf()).param("version", "0"))
                .andExpect(redirectedUrl(item + "/edit"));
        mvc.perform(get(PATH).with(user("admin").roles("ADMIN")))
                .andExpect(content().string(containsString("新名称")));
    }

    @Test
    void onlyAdminMayManageCatalogAndWritesRequireCsrf() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().is3xxRedirection());
        mvc.perform(get(PATH).with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post(PATH).with(user("customer").roles("CUSTOMER")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(PATH).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }
}
