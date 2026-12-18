package cn.zhijian.shop.customer;

import java.security.Principal;
import java.util.UUID;

import cn.zhijian.shop.order.OrderQueries;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class CheckoutController {
    private final CheckoutService checkout;
    private final OrderQueries orders;

    CheckoutController(CheckoutService checkout, OrderQueries orders) {
        this.checkout = checkout;
        this.orders = orders;
    }

    @GetMapping("/checkout")
    String review(Principal principal, Model model, RedirectAttributes redirect) {
        var preview = checkout.preview(principal.getName());
        if (preview.items().isEmpty()) {
            redirect.addFlashAttribute("notice", "当前没有可结算的商品，请检查购物车。");
            return "redirect:/cart";
        }
        model.addAttribute("preview", preview);
        model.addAttribute("checkoutKey", UUID.randomUUID());
        if (!model.containsAttribute("shipping")) {
            model.addAttribute("shipping", new Shipping("", "", ""));
        }
        return "checkout";
    }

    @PostMapping("/checkout")
    String place(Principal principal, @RequestParam UUID checkoutKey, @RequestParam String fingerprint,
                 @ModelAttribute Shipping shipping, RedirectAttributes redirect) {
        String warning = shipping.validationError();
        if (warning == null) {
            try {
                long id = checkout.place(principal.getName(), checkoutKey, fingerprint, shipping);
                return "redirect:/orders/" + id;
            } catch (CheckoutService.CartChanged changed) {
                warning = "商品或购物车已更新，请重新确认明细和金额。";
            }
        }
        redirect.addFlashAttribute("shipping", shipping);
        redirect.addFlashAttribute("warning", warning);
        return "redirect:/checkout";
    }

    @PostMapping("/orders/{id}/pay")
    String pay(Principal principal, @PathVariable long id, @RequestParam CheckoutService.PaymentOutcome outcome,
               RedirectAttributes redirect) {
        try {
            checkout.pay(principal.getName(), id, outcome);
            if (outcome == CheckoutService.PaymentOutcome.FAILURE) {
                redirect.addFlashAttribute("paymentError", "模拟支付失败，请重试。");
            }
        } catch (CheckoutService.UnavailableItem unavailable) {
            redirect.addFlashAttribute("paymentError", unavailable.getMessage());
        }
        return "redirect:/orders/" + id;
    }

    @GetMapping("/orders")
    String history(Principal principal, Model model) {
        model.addAttribute("orders", checkout.history(principal.getName()));
        return "orders";
    }

    @GetMapping("/orders/{id}")
    String confirmation(Principal principal, @PathVariable long id, Model model) {
        var order = orders.forCustomer(principal.getName(), id);
        model.addAttribute("order", order);
        model.addAttribute("lines", orders.lines(order));
        return "order-confirmation";
    }
}
