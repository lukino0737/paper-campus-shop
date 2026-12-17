package cn.zhijian.shop;

import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class ShopSecurity {
    @Bean
    PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    UserDetailsService customerAccounts(JdbcClient db) {
        return email -> db.sql("""
                        SELECT c.email, c.password_hash, a.customer_id AS admin_id
                        FROM customers c LEFT JOIN shop_admins a ON a.customer_id = c.id
                        WHERE c.email = ?
                        """)
                .param(email.strip().toLowerCase(Locale.ROOT))
                .query((row, index) -> User.withUsername(row.getString("email"))
                        .password(row.getString("password_hash"))
                        .roles(row.getObject("admin_id") == null ? "CUSTOMER" : "ADMIN")
                        .build())
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("账号不存在"));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(requests -> requests
                .requestMatchers("/", "/login", "/register", "/css/**", "/error").permitAll()
                .requestMatchers("/admin", "/admin/**").hasRole("ADMIN")
                .requestMatchers("/account", "/cart", "/cart/**", "/checkout", "/orders",
                        "/orders/{id}", "/orders/{id}/pay")
                        .authenticated()
                .anyRequest().denyAll())
                .formLogin(form -> form.loginPage("/login").usernameParameter("email")
                        .defaultSuccessUrl("/account").permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/login?logout")
                        .deleteCookies("JSESSIONID"))
                .build();
    }
}
