package cn.zhijian.shop.admin;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class SalesReportController {
    private final SalesReportService sales;

    SalesReportController(SalesReportService sales) {
        this.sales = sales;
    }

    @GetMapping("/admin/sales")
    String report(@RequestParam(defaultValue = "") String start,
                  @RequestParam(defaultValue = "") String end, Model model) {
        model.addAttribute("start", start);
        model.addAttribute("end", end);
        try {
            LocalDate from = start.isBlank() ? null : LocalDate.parse(start);
            LocalDate to = end.isBlank() ? null : LocalDate.parse(end);
            if ((from != null && (from.getYear() < 1000 || from.getYear() > 9998))
                    || (to != null && (to.getYear() < 1000 || to.getYear() > 9998))) {
                model.addAttribute("error", "日期年份应在 1000 至 9998 之间。");
            } else if (from != null && to != null && from.isAfter(to)) {
                model.addAttribute("error", "开始日期不能晚于结束日期。");
            } else {
                model.addAttribute("report", sales.report(from, to));
            }
        } catch (DateTimeParseException ex) {
            model.addAttribute("error", "请输入有效的日期。");
        }
        return "admin-sales";
    }
}
