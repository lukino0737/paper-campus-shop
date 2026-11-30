package cn.zhijian.shop.customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:accounts;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class AccountTests {
    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void registeredCustomerCanSignInAndEndSession() throws Exception {
        String password = "Account-test-123";
        mvc.perform(post("/register").with(csrf()).param("email", "customer@example.org")
                        .param("password", password).param("confirmation", password))
                .andExpect(redirectedUrl("/register"));
        var login = mvc.perform(post("/login").with(csrf()).param("email", " CUSTOMER@example.org ")
                        .param("password", password))
                .andExpect(redirectedUrl("/account")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get("/account").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("customer@example.org")))
                .andExpect(content().string(containsString("退出登录")));
        mvc.perform(post("/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(redirectedUrl("/login?logout"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/login?logout")).andExpect(status().isOk())
                .andExpect(content().string(containsString("已退出登录")));
    }

    @Test
    void guestsAreDirectedToLogin() throws Exception {
        mvc.perform(get("/account")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", endsWith("/login")));
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(containsString("current-password")))
                .andExpect(content().string(containsString("_csrf")));
    }

    @Test
    void invalidCredentialsLeaveTheVisitorSignedOut() throws Exception {
        mvc.perform(post("/login").with(csrf()).param("email", "missing@example.org")
                        .param("password", "incorrect"))
                .andExpect(redirectedUrl("/login?error")).andExpect(unauthenticated());
        mvc.perform(get("/login").param("error", ""))
                .andExpect(content().string(containsString("邮箱或密码不正确")));
        mvc.perform(post("/login").param("email", "missing@example.org").param("password", "invalid"))
                .andExpect(status().isForbidden());
    }
}
