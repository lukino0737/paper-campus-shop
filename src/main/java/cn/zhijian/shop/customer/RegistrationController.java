package cn.zhijian.shop.customer;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class RegistrationController {
    private static final Pattern EMAIL = Pattern.compile(
            "[a-z0-9_+%'-]+(?:\\.[a-z0-9_+%'-]+)*@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
            + "(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+");

    private final JdbcClient db;
    private final PasswordEncoder passwords;

    RegistrationController(JdbcClient db, PasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    @GetMapping("/")
    String home() {
        return "redirect:/register";
    }

    @GetMapping("/register")
    String form(Model model) {
        model.addAttribute("errors", Map.of());
        return "register";
    }

    @PostMapping("/register")
    String register(@RequestParam(defaultValue = "") String email,
                    @RequestParam(defaultValue = "") String password,
                    @RequestParam(defaultValue = "") String confirmation,
                    Model model, RedirectAttributes redirect) {
        String address = email.strip().toLowerCase(Locale.ROOT);
        Map<String, String> errors = new LinkedHashMap<>();
        if (address.length() > 254 || address.indexOf('@') > 64 || !EMAIL.matcher(address).matches()) {
            errors.put("email", "请输入有效的电子邮箱地址。");
        }
        int length = password.codePointCount(0, password.length());
        if (length < 8 || length > 128) {
            errors.put("password", "密码长度应为 8 至 128 个字符。");
        }
        if (!password.equals(confirmation)) {
            errors.put("confirmation", "两次输入的密码不同，请重新确认。");
        }
        if (errors.isEmpty()) {
            try {
                db.sql("INSERT INTO customers (email, password_hash) VALUES (?, ?)")
                        .params(address, passwords.encode(password)).update();
                redirect.addFlashAttribute("registeredEmail", address);
                return "redirect:/register";
            } catch (DuplicateKeyException duplicate) {
                errors.put("email", "该邮箱已注册，请使用其他邮箱。");
            }
        }
        model.addAttribute("email", address);
        model.addAttribute("errors", errors);
        return "register";
    }
}
