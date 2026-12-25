package cn.zhijian.shop.admin;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sales;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password="
})
@Transactional
class SalesReportTests {
    @Autowired WebApplicationContext context;
    @Autowired JdbcClient db;
    @Autowired SalesReportService sales;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        db.sql("INSERT INTO customers (id,email,password_hash) VALUES (1,'buyer@example.org','hash')").update();
        db.sql("""
                INSERT INTO products (id,name,price,stock,on_sale,deleted) VALUES
                (1,'现款',99,0,FALSE,TRUE),(2,'徽章',6,5,TRUE,FALSE)
                """).update();
        db.sql("""
                INSERT INTO shop_orders (id,customer_id,checkout_key,status,recipient,phone,address,total) VALUES
                (1,1,'a','SHIPPED','甲','1','东门',20.05),
                (2,1,'b','PENDING_SHIPMENT','甲','1','东门',8.90),
                (3,1,'c','PENDING_SHIPMENT','甲','1','东门',6.00),
                (4,1,'d','PENDING_PAYMENT','甲','1','东门',60.00)
                """).update();
        db.sql("""
                INSERT INTO order_items (order_id,product_id,product_name,unit_price,quantity) VALUES
                (1,1,'明信片',7.90,2),(1,2,'徽章',4.25,1),(2,1,'校园明信片',8.90,1),
                (3,2,'徽章',6,1),(4,2,'徽章',6,10)
                """).update();
        db.sql("""
                INSERT INTO order_payments (order_id,paid_at) VALUES
                (1,'2026-10-01 00:00:00'),(2,'2026-10-01 23:59:59'),(3,'2026-10-02 00:00:00')
                """).update();
    }

    @Test
    void onlyAdministratorsCanViewSales() throws Exception {
        mvc.perform(get("/admin/sales")).andExpect(header().string("Location", endsWith("/login")));
        mvc.perform(get("/admin/sales").with(user("buyer"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin").with(user("manager").roles("ADMIN")))
                .andExpect(content().string(containsString("href=\"/admin/sales\"")));
    }

    @Test
    void countsPaidOrdersOnceAndUsesHistoricalLinePrices() throws Exception {
        var report = sales.report(null, null);
        assertThat(report.orders()).isEqualTo(3);
        assertThat(report.units()).isEqualTo(5);
        assertThat(report.revenue()).isEqualByComparingTo("34.95");
        assertThat(report.average()).isEqualByComparingTo("11.65");
        assertThat(report.peak()).isEqualByComparingTo("28.95");
        assertThat(report.days()).extracting(SalesReportService.Day::orders).containsExactly(1L, 2L);
        assertThat(report.products()).extracting(SalesReportService.Product::productName)
                .containsExactly("校园明信片", "徽章");
        assertThat(report.products().getFirst().units()).isEqualTo(3);
        assertThat(report.products().getFirst().revenue()).isEqualByComparingTo("24.70");
        mvc.perform(get("/admin/sales").with(user("manager").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("¥34.95")))
                .andExpect(content().string(containsString("¥10.25")))
                .andExpect(content().string(not(containsString("现款"))));
    }

    @Test
    void includesBothEndpointsAndSupportsOpenEndedRanges() throws Exception {
        var day = LocalDate.of(2026, 10, 1);
        assertThat(sales.report(null, day).orders()).isEqualTo(2);
        assertThat(sales.report(day.plusDays(1), null).orders()).isEqualTo(1);
        mvc.perform(get("/admin/sales").with(user("manager").roles("ADMIN"))
                        .param("start", day.toString()).param("end", day.toString()))
                .andExpect(content().string(containsString("¥28.95")))
                .andExpect(content().string(containsString("¥14.48")))
                .andExpect(content().string(not(containsString("2026-10-02"))));
    }

    @Test
    void emptyPeriodHasZeroTotalsAndNoRanking() throws Exception {
        mvc.perform(get("/admin/sales").with(user("manager").roles("ADMIN")).param("end", "2026-09-30"))
                .andExpect(content().string(containsString("¥0.00")))
                .andExpect(content().string(containsString("暂无已付款订单")))
                .andExpect(content().string(not(containsString("商品销售排行"))));
    }

    @Test
    void invalidRangesDoNotFallBackToAllSales() throws Exception {
        var admin = user("manager").roles("ADMIN");
        mvc.perform(get("/admin/sales").with(admin).param("start", "2026-02-29"))
                .andExpect(content().string(containsString("请输入有效的日期")))
                .andExpect(model().attributeDoesNotExist("report"));
        mvc.perform(get("/admin/sales").with(admin).param("start", "2026-10-02").param("end", "2026-10-01"))
                .andExpect(content().string(containsString("开始日期不能晚于结束日期")))
                .andExpect(model().attributeDoesNotExist("report"));
    }
}
