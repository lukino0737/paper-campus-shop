package cn.zhijian.shop.customer;

import java.security.Principal;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class AccountController {
    @GetMapping("/")
    String home(Principal principal) {
        return principal == null ? "redirect:/register" : "redirect:/account";
    }

    @GetMapping("/login")
    String login(Principal principal) {
        return principal == null ? "login" : "redirect:/account";
    }

    @GetMapping("/account")
    String account(Principal principal, Model model) {
        model.addAttribute("email", principal.getName());
        return "account";
    }
}
