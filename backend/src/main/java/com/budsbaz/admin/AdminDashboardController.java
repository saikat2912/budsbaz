package com.budsbaz.admin;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.budsbaz.catalog.CatalogAdmin;

@Controller
class AdminDashboardController {

    private final CatalogAdmin catalog;
    private final AuditLog audit;

    AdminDashboardController(CatalogAdmin catalog, AuditLog audit) {
        this.catalog = catalog;
        this.audit = audit;
    }

    @GetMapping("/admin")
    String dashboard(Model model) {
        model.addAttribute("stats", catalog.stats());
        model.addAttribute("recent", audit.latest(10));
        return "admin/dashboard";
    }

    @GetMapping("/admin/audit")
    String auditLog(Model model) {
        model.addAttribute("entries", audit.latest(200));
        return "admin/audit";
    }
}
