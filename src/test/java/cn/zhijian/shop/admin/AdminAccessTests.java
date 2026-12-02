package cn.zhijian.shop.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:admin;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class AdminAccessTests {
    private static final String EMAIL = "shop@example.org";
    private static final String PASSWORD = "local-test-password";

    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        db.sql("DELETE FROM customers").update();
    }

    @Test
    void guestMustSignIn() throws Exception {
        mvc.perform(get("/admin")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", endsWith("/login")));
    }

    @Test
    void newCustomerCannotOpenAdminPages() throws Exception {
        register();
        var session = login();
        mvc.perform(get("/account").session(session)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("进入管理后台"))));
        mvc.perform(get("/admin").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void databaseGrantControlsAdminAccessAtLogin() throws Exception {
        register();
        db.sql("INSERT INTO shop_admins (customer_id) SELECT id FROM customers WHERE email = ?")
                .param(EMAIL).update();
        var session = login();
        mvc.perform(get("/account").session(session))
                .andExpect(content().string(containsString("进入管理后台")));
        mvc.perform(get("/admin").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("当前管理员")))
                .andExpect(content().string(containsString(EMAIL)));
        mvc.perform(post("/logout").session(session).with(csrf())).andExpect(status().is3xxRedirection());
        db.sql("DELETE FROM shop_admins").update();
        mvc.perform(get("/admin").session(login())).andExpect(status().isForbidden());
    }

    private void register() throws Exception {
        mvc.perform(post("/register").with(csrf()).param("email", EMAIL)
                        .param("password", PASSWORD).param("confirmation", PASSWORD))
                .andExpect(redirectedUrl("/register"));
    }

    private MockHttpSession login() throws Exception {
        var result = mvc.perform(post("/login").with(csrf()).param("email", EMAIL)
                        .param("password", PASSWORD))
                .andExpect(redirectedUrl("/account")).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
