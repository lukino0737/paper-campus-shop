package cn.zhijian.shop.customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:registration;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class RegistrationTests {
    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    @Autowired PasswordEncoder passwords;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        db.sql("DELETE FROM customers").update();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void rendersRegistrationFormWithCsrf() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/register"));
        mvc.perform(get("/register")).andExpect(status().isOk())
                .andExpect(content().string(containsString("创建账号")))
                .andExpect(content().string(containsString("_csrf")));
    }

    @Test
    void registersOnceWithNormalizedEmailAndHashedPassword() throws Exception {
        String password = "test-secret-123";
        mvc.perform(post("/register").with(csrf()).param("email", "  A@Example.org  ")
                .param("password", password).param("confirmation", password))
                .andExpect(redirectedUrl("/register"))
                .andExpect(flash().attribute("registeredEmail", "a@example.org"));
        String hash = db.sql("SELECT password_hash FROM customers WHERE email = 'a@example.org'")
                .query(String.class).single();
        assertThat(passwords.matches(password, hash)).isTrue();
        mvc.perform(post("/register").with(csrf()).param("email", "a@example.org")
                .param("password", password).param("confirmation", password))
                .andExpect(content().string(containsString("该邮箱已注册")));
        assertThat(customerCount()).isEqualTo(1);
    }

    @Test
    void rejectsInvalidFieldsWithoutRedisplayingPassword() throws Exception {
        mvc.perform(post("/register").with(csrf()).param("email", "bad-address")
                .param("password", "secret7").param("confirmation", "different"))
                .andExpect(content().string(containsString("有效的电子邮箱")))
                .andExpect(content().string(containsString("密码长度")))
                .andExpect(content().string(containsString("重新确认")))
                .andExpect(content().string(not(containsString("secret7"))));
        assertThat(customerCount()).isZero();
    }

    @Test
    void requiresCsrfForRegistration() throws Exception {
        mvc.perform(post("/register").param("email", "a@example.org")
                .param("password", "test12345").param("confirmation", "test12345"))
                .andExpect(status().isForbidden());
        assertThat(customerCount()).isZero();
    }

    private int customerCount() {
        return db.sql("SELECT COUNT(*) FROM customers").query(Integer.class).single();
    }
}
