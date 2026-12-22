package cn.zhijian.shop.customer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;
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
        "shop.mail.from=shop@example.org",
        "spring.datasource.url=jdbc:h2:mem:checkout;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class CheckoutTests {
    @TestConfiguration(proxyBeanMethods = false)
    static class MailTestConfig {
        @Bean
        TestMailbox mailbox() {
            return new TestMailbox();
        }
    }

    static class TestMailbox implements MailSender {
        final List<SimpleMailMessage> messages = new ArrayList<>();
        boolean reject;

        @Override
        public void send(SimpleMailMessage... mail) {
            if (reject) {
                throw new MailSendException("Test SMTP rejection");
            }
            messages.addAll(List.of(mail));
        }
    }

    @Autowired TestMailbox mailbox;
    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mailbox.messages.clear();
        mailbox.reject = false;
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (String table : new String[]{"order_shipments", "order_payments", "order_items", "shop_orders", "cart_items", "products", "customers"}) {
            db.sql("DELETE FROM " + table).update();
        }
        db.sql("INSERT INTO customers(id,email,password_hash) VALUES (1,'buyer','unused'),(2,'other','unused')").update();
        db.sql("""
                INSERT INTO products(id,name,price,stock,on_sale)
                VALUES (1,'校园明信片',8.90,3,TRUE),(2,'帆布包',20.00,1,FALSE)
                """).update();
        db.sql("INSERT INTO cart_items VALUES (1,1,2),(1,2,1),(2,1,1)").update();
    }

    record Form(UUID key, String fingerprint) {}

    private Form review(String expectedTotal) throws Exception {
        var model = mvc.perform(get("/checkout").with(user("buyer")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("应付合计 ¥" + expectedTotal)))
                .andReturn().getModelAndView().getModel();
        var preview = (CheckoutService.Preview) model.get("preview");
        return new Form((UUID) model.get("checkoutKey"), preview.fingerprint());
    }

    private MockHttpServletRequestBuilder submit(Form form, String phone) {
        return post("/checkout").with(user("buyer")).with(csrf()).param("checkoutKey", form.key().toString())
                .param("fingerprint", form.fingerprint()).param("recipient", "陈同学").param("phone", phone)
                .param("address", "校园东门收发室");
    }

    @Test
    void createsOnePrivatePendingOrderWithOriginalPricesAndShipping() throws Exception {
        Form form = review("17.80");
        String receipt = mvc.perform(submit(form, "13800000000")).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        assertThat(receipt).startsWith("/orders/");
        mvc.perform(submit(form, "13800000000")).andExpect(redirectedUrl(receipt));
        assertThat(db.sql("SELECT COUNT(*) FROM shop_orders").query(Integer.class).single()).isOne();
        assertThat(db.sql("SELECT stock FROM products WHERE id=1").query(Integer.class).single()).isEqualTo(3);
        assertThat(db.sql("SELECT product_id FROM cart_items WHERE customer_id=1").query(Long.class).list())
                .containsExactly(2L);
        assertThat(db.sql("SELECT quantity FROM cart_items WHERE customer_id=2").query(Integer.class).single()).isOne();
        db.sql("UPDATE products SET name='新版',price=12.50,deleted=TRUE WHERE id=1").update();
        mvc.perform(get(receipt).with(user("buyer"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("待付款")))
                .andExpect(content().string(containsString("校园明信片")))
                .andExpect(content().string(containsString("¥8.90 × 2 件")))
                .andExpect(content().string(containsString("校园东门收发室")));
        mvc.perform(get(receipt).with(user("other"))).andExpect(status().isNotFound());
        mvc.perform(get(receipt)).andExpect(status().is3xxRedirection());
    }

    @Test
    void requiresNewConfirmationAfterPriceOrAvailabilityChanges() throws Exception {
        Form form = review("17.80");
        db.sql("UPDATE products SET price=10 WHERE id=1").update();
        mvc.perform(submit(form, "13800000000")).andExpect(redirectedUrl("/checkout"))
                .andExpect(flash().attributeExists("warning", "shipping"));
        db.sql("UPDATE products SET stock=0 WHERE id=1").update();
        mvc.perform(submit(form, "13800000000")).andExpect(redirectedUrl("/checkout"));
        mvc.perform(get("/checkout").with(user("buyer"))).andExpect(redirectedUrl("/cart"));
        assertThat(db.sql("SELECT COUNT(*) FROM shop_orders").query(Integer.class).single()).isZero();
        assertThat(db.sql("SELECT COUNT(*) FROM cart_items").query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void rejectsInvalidShippingAndRequiresLoginAndCsrf() throws Exception {
        mvc.perform(get("/checkout")).andExpect(status().is3xxRedirection());
        mvc.perform(post("/checkout").with(user("buyer"))).andExpect(status().isForbidden());
        mvc.perform(submit(review("17.80"), "123")).andExpect(redirectedUrl("/checkout"))
                .andExpect(flash().attributeExists("warning", "shipping"));
        assertThat(db.sql("SELECT COUNT(*) FROM shop_orders").query(Integer.class).single()).isZero();
    }

    private String createOrder() throws Exception {
        return mvc.perform(submit(review("17.80"), "13800000000")).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
    }

    private MockHttpServletRequestBuilder payment(String receipt, String outcome) {
        return post(receipt + "/pay").with(user("buyer")).with(csrf()).param("outcome", outcome);
    }

    private void assertPending() {
        assertThat(db.sql("SELECT status FROM shop_orders").query(String.class).single()).isEqualTo("PENDING_PAYMENT");
        assertThat(db.sql("SELECT COUNT(*) FROM order_payments").query(Integer.class).single()).isZero();
        assertThat(db.sql("SELECT stock FROM products WHERE id=1").query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void failedPaymentCanBeRetriedAndSuccessfulPaymentIsRecordedOnce() throws Exception {
        String receipt = createOrder();
        mvc.perform(payment(receipt, "FAILURE")).andExpect(redirectedUrl(receipt))
                .andExpect(flash().attributeExists("paymentError"));
        assertPending();
        db.sql("UPDATE products SET price=21.00 WHERE id=1").update();
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt));
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt));
        mvc.perform(get(receipt).with(user("buyer"))).andExpect(content().string(containsString("待发货")))
                .andExpect(content().string(containsString("已付合计 ¥17.80")))
                .andExpect(content().string(not(containsString("模拟支付失败"))));
        assertThat(db.sql("SELECT stock FROM products WHERE id=1").query(Integer.class).single()).isOne();
        assertThat(db.sql("SELECT version FROM products WHERE id=1").query(Long.class).single()).isOne();
        assertThat(db.sql("SELECT COUNT(paid_at) FROM order_payments").query(Integer.class).single()).isOne();
    }

    @Test
    void unavailableProductRollsBackEarlierDeductions() throws Exception {
        db.sql("UPDATE products SET on_sale=TRUE WHERE id=2").update();
        Form form = review("37.80");
        String receipt = mvc.perform(submit(form, "13800000000")).andReturn().getResponse().getRedirectedUrl();
        // Product 2 is processed first, then product 1 fails its availability check.
        db.sql("UPDATE products SET on_sale=FALSE WHERE id=1").update();
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt))
                .andExpect(flash().attributeExists("paymentError"));
        assertPending();
        assertThat(db.sql("SELECT stock FROM products WHERE id=2").query(Integer.class).single()).isOne();
        assertThat(db.sql("SELECT version FROM products WHERE id=2").query(Long.class).single()).isZero();
        db.sql("UPDATE products SET on_sale=TRUE, stock=1 WHERE id=1").update();
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(flash().attributeExists("paymentError"));
        assertThat(db.sql("SELECT stock FROM products WHERE id=2").query(Integer.class).single()).isOne();
        assertThat(db.sql("SELECT COUNT(*) FROM order_payments").query(Integer.class).single()).isZero();
    }

    @Test
    void onlyOwnerCanPayWithValidForm() throws Exception {
        String receipt = createOrder();
        mvc.perform(post(receipt + "/pay").with(user("other")).with(csrf()).param("outcome", "SUCCESS"))
                .andExpect(status().isNotFound());
        mvc.perform(post(receipt + "/pay").with(user("buyer")).param("outcome", "SUCCESS"))
                .andExpect(status().isForbidden());
        mvc.perform(payment(receipt, "UNKNOWN")).andExpect(status().isBadRequest());
        assertPending();
    }

    @Test
    void historyIsPrivateAndLinksToTheOriginalOrderForPayment() throws Exception {
        mvc.perform(get("/orders")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/account").with(user("buyer")))
                .andExpect(content().string(containsString("href=\"/orders\"")));
        String receipt = createOrder();
        db.sql("UPDATE products SET name='改名后', price=99.00 WHERE id=1").update();
        mvc.perform(get("/orders").with(user("other"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("还没有订单")))
                .andExpect(content().string(not(containsString(receipt))));
        mvc.perform(get("/orders").with(user("buyer"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("校园明信片")))
                .andExpect(content().string(containsString("共 2 件 · ¥17.80")))
                .andExpect(content().string(containsString("待付款")))
                .andExpect(content().string(containsString("href=\"" + receipt + "#payment\"")));
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt));
        mvc.perform(get("/orders").with(user("buyer")))
                .andExpect(content().string(containsString("待发货")))
                .andExpect(content().string(containsString("href=\"" + receipt + "\"")))
                .andExpect(content().string(not(containsString("继续付款"))));
    }

    @Test
    void historyGroupsMultipleLinesAndOrdersTiesByNewestId() throws Exception {
        String first = createOrder();
        db.sql("UPDATE products SET on_sale=TRUE WHERE id=2").update();
        db.sql("INSERT INTO cart_items VALUES (1,1,2)").update();
        Form form = review("37.80");
        String second = mvc.perform(submit(form, "13800000000")).andReturn().getResponse().getRedirectedUrl();
        db.sql("UPDATE shop_orders SET created_at='2026-12-01 11:00:00'").update();
        String html = mvc.perform(get("/orders").with(user("buyer"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("共 3 件 · ¥37.80")))
                .andExpect(content().string(containsString("等 2 种商品")))
                .andExpect(content().string(containsString("2026-12-01 11:00:00")))
                .andReturn().getResponse().getContentAsString();
        assertThat(html).containsSubsequence("href=\"" + second + "\"", "href=\"" + first + "\"");
    }

    @Test
    void adminCanFilterInspectAndShipPaidOrdersOnce() throws Exception {
        String receipt = createOrder();
        String detail = "/admin" + receipt;
        var admin = user("manager").roles("ADMIN");
        mvc.perform(get("/admin/orders").with(admin).param("status", "PENDING_PAYMENT"))
                .andExpect(content().string(containsString(detail)));
        mvc.perform(get(detail).with(admin)).andExpect(content().string(not(containsString("确认发货"))))
                .andExpect(content().string(not(containsString("模拟支付失败"))));
        mvc.perform(post(detail + "/ship").with(admin).with(csrf())).andExpect(redirectedUrl(detail));
        assertPending();
        assertThat(mailbox.messages).isEmpty();
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt));
        mvc.perform(get("/admin/orders").with(admin).param("status", "PENDING_PAYMENT"))
                .andExpect(content().string(not(containsString(detail))));
        mvc.perform(get("/admin/orders").with(admin).param("status", "PENDING_SHIPMENT"))
                .andExpect(content().string(containsString(detail)));
        mvc.perform(get(detail).with(admin)).andExpect(content().string(containsString("确认发货")))
                .andExpect(content().string(containsString("校园东门收发室")))
                .andExpect(content().string(containsString("校园明信片")))
                .andExpect(content().string(containsString("13800000000")));
        mvc.perform(post(detail + "/ship").with(admin).with(csrf())).andExpect(redirectedUrl(detail));
        mvc.perform(post(detail + "/ship").with(admin).with(csrf()))
                .andExpect(flash().attribute("notice", "该订单已发货，无需重复操作。"));
        mvc.perform(get("/admin/orders").with(admin).param("status", "SHIPPED"))
                .andExpect(content().string(containsString(detail)));
        mvc.perform(get(detail).with(admin)).andExpect(content().string(not(containsString("确认发货"))));
        mvc.perform(get("/orders").with(user("buyer"))).andExpect(content().string(containsString("已发货")));
        mvc.perform(get(receipt).with(user("buyer"))).andExpect(content().string(containsString("已发货")))
                .andExpect(content().string(containsString("<time")));
        assertThat(mailbox.messages).hasSize(1);
        assertThat(db.sql("SELECT COUNT(shipped_at) FROM order_shipments").query(Integer.class).single()).isOne();
        assertThat(db.sql("SELECT stock FROM products WHERE id=1").query(Integer.class).single()).isOne();
    }

    @Test
    void shippingRequiresAdminCsrfAndPaymentRecord() throws Exception {
        String detail = "/admin" + createOrder();
        var admin = user("manager").roles("ADMIN");
        var buyer = user("buyer").roles("CUSTOMER");
        mvc.perform(get("/admin/orders")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/orders").with(buyer)).andExpect(status().isForbidden());
        mvc.perform(get(detail).with(buyer)).andExpect(status().isForbidden());
        mvc.perform(post(detail + "/ship").with(buyer).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(detail + "/ship").with(admin)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/orders/9999/ship").with(admin).with(csrf())).andExpect(status().isNotFound());
        db.sql("UPDATE shop_orders SET status='PENDING_SHIPMENT'").update();
        mvc.perform(post(detail + "/ship").with(admin).with(csrf()))
                .andExpect(flash().attribute("notice", "请先确认订单已付款。"));
        assertThat(db.sql("SELECT COUNT(*) FROM order_shipments").query(Integer.class).single()).isZero();
    }

    @Test
    void failedNotificationKeepsShipmentAndAllowsOneAdminRetry() throws Exception {
        String receipt = createOrder();
        String detail = "/admin" + receipt;
        String retry = detail + "/email/retry";
        var admin = user("manager").roles("ADMIN");
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt));
        mailbox.reject = true;
        mvc.perform(post(detail + "/ship").with(admin).with(csrf())).andExpect(redirectedUrl(detail));
        mvc.perform(get(detail).with(admin)).andExpect(content().string(containsString("邮件发送失败")))
                .andExpect(content().string(containsString("重试发送邮件")));
        mvc.perform(get(receipt).with(user("buyer"))).andExpect(content().string(containsString("已发货")));
        mailbox.reject = false;
        mvc.perform(post(detail + "/ship").with(admin).with(csrf())).andExpect(redirectedUrl(detail));
        mvc.perform(post(retry).with(user("buyer")).with(csrf()).param("attempts", "1"))
                .andExpect(status().isForbidden());
        mvc.perform(post(retry).with(admin).param("attempts", "1")).andExpect(status().isForbidden());
        assertThat(mailbox.messages).isEmpty();
        db.sql("UPDATE products SET name='新款',price=100 WHERE id=1").update();
        mvc.perform(post(retry).with(admin).with(csrf()).param("attempts", "1")).andExpect(redirectedUrl(detail));
        mvc.perform(post(retry).with(admin).with(csrf()).param("attempts", "1")).andExpect(redirectedUrl(detail));
        mvc.perform(post(retry).with(admin).with(csrf()).param("attempts", "2")).andExpect(redirectedUrl(detail));
        assertThat(mailbox.messages).hasSize(1);
        var mail = mailbox.messages.getFirst();
        assertThat(mail.getTo()).containsExactly("buyer");
        assertThat(mail.getSubject()).contains("#" + receipt.substring(receipt.lastIndexOf('/') + 1), "已发货");
        assertThat(mail.getText()).contains("校园明信片 × 2 件", "¥8.90", "¥17.80").doesNotContain("13800000000");
        mvc.perform(get(detail).with(admin)).andExpect(content().string(containsString("邮件服务器已接收")))
                .andExpect(content().string(not(containsString("重试发送邮件"))));
        assertThat(db.sql("SELECT attempts FROM shipment_emails").query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    void interruptedSendCanBeRetriedOnlyAfterTimeout() throws Exception {
        String receipt = createOrder();
        String detail = "/admin" + receipt;
        String retry = detail + "/email/retry";
        var admin = user("manager").roles("ADMIN");
        mvc.perform(payment(receipt, "SUCCESS")).andExpect(redirectedUrl(receipt));
        mailbox.reject = true;
        mvc.perform(post(detail + "/ship").with(admin).with(csrf())).andExpect(redirectedUrl(detail));
        mailbox.reject = false;
        db.sql("UPDATE shipment_emails SET status='SENDING', started_at=?").param(LocalDateTime.now()).update();
        mvc.perform(get(detail).with(admin)).andExpect(content().string(containsString("发送中")))
                .andExpect(content().string(not(containsString("重试发送邮件"))));
        mvc.perform(post(retry).with(admin).with(csrf()).param("attempts", "1")).andExpect(redirectedUrl(detail));
        assertThat(mailbox.messages).isEmpty();

        db.sql("UPDATE shipment_emails SET started_at=?").param(LocalDateTime.now().minusMinutes(6)).update();
        mvc.perform(get(detail).with(admin)).andExpect(content().string(containsString("发送结果尚未确认")))
                .andExpect(content().string(containsString("重试发送邮件")));
        mvc.perform(post(retry).with(admin).with(csrf()).param("attempts", "1")).andExpect(redirectedUrl(detail));
        assertThat(mailbox.messages).hasSize(1);
    }
}
