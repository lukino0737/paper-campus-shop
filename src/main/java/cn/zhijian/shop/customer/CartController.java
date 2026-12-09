package cn.zhijian.shop.customer;

import java.math.BigDecimal;
import java.security.Principal;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/cart")
class CartController {
    private final CartService cart;

    CartController(CartService cart) {
        this.cart = cart;
    }

    @GetMapping
    String view(Principal principal, Model model) {
        var items = cart.items(principal.getName());
        var total = items.stream().filter(CartService.Item::available).map(CartService.Item::subtotal)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        model.addAttribute("items", items);
        model.addAttribute("canCheckout", total.signum() > 0);
        model.addAttribute("total", total.toPlainString());
        return "cart";
    }

    @PostMapping("/{productId}/add")
    String add(@PathVariable long productId, Principal principal, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", cart.add(principal.getName(), productId));
        return "redirect:/cart";
    }

    @PostMapping("/{productId}/quantity")
    String update(@PathVariable long productId, @RequestParam int quantity, Principal principal,
                  RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", cart.update(principal.getName(), productId, quantity));
        return "redirect:/cart";
    }

    @PostMapping("/{productId}/remove")
    String remove(@PathVariable long productId, Principal principal) {
        cart.remove(principal.getName(), productId);
        return "redirect:/cart";
    }
}
