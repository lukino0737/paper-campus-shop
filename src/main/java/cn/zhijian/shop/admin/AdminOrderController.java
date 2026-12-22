package cn.zhijian.shop.admin;

import cn.zhijian.shop.order.OrderQueries;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/orders")
class AdminOrderController {
    private final AdminOrderService service;
    private final OrderQueries orders;
    private final ShipmentEmailService emails;

    AdminOrderController(AdminOrderService service, OrderQueries orders, ShipmentEmailService emails) {
        this.service = service;
        this.orders = orders;
        this.emails = emails;
    }

    @GetMapping
    String list(@RequestParam(required = false) AdminOrderService.Status status, Model model) {
        model.addAttribute("orders", service.list(status));
        model.addAttribute("statuses", AdminOrderService.Status.values());
        model.addAttribute("selected", status);
        return "admin-orders";
    }

    @GetMapping("/{id}")
    String detail(@PathVariable long id, Model model) {
        var order = orders.forAdmin(id);
        model.addAttribute("order", order);
        model.addAttribute("lines", orders.lines(order));
        if (order.shippedAt() != null) {
            model.addAttribute("delivery", emails.delivery(id));
        }
        return "admin-order";
    }

    @PostMapping("/{id}/ship")
    String ship(@PathVariable long id, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", service.ship(id));
        emails.send(id, 0);
        return "redirect:/admin/orders/" + id;
    }

    @PostMapping("/{id}/email/retry")
    String retryEmail(@PathVariable long id, @RequestParam int attempts) {
        emails.send(id, attempts);
        return "redirect:/admin/orders/" + id;
    }
}
