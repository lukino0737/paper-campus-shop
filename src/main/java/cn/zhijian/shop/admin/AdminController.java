package cn.zhijian.shop.admin;

import java.security.Principal;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class AdminController {
    @GetMapping({"/admin", "/admin/"})
    String dashboard(Principal principal, Model model) {
        model.addAttribute("email", principal.getName());
        return "admin";
    }
}
