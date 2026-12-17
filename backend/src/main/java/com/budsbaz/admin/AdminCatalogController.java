package com.budsbaz.admin;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.budsbaz.catalog.CatalogAdmin;
import com.budsbaz.catalog.CatalogAdmin.ModelDetail;
import com.budsbaz.catalog.CatalogAdmin.ModelUpdate;
import com.budsbaz.catalog.CompatConfidence;
import com.budsbaz.catalog.PartType;
import com.budsbaz.platform.ApiException;

/** Catalog editor (admin page A-04). Every change is written to the audit log. */
@Controller
@RequestMapping("/admin/catalog")
class AdminCatalogController {

    private final CatalogAdmin catalog;
    private final AuditLog audit;
    private final AdminUsers users;

    AdminCatalogController(CatalogAdmin catalog, AuditLog audit, AdminUsers users) {
        this.catalog = catalog;
        this.audit = audit;
        this.users = users;
    }

    @GetMapping
    String brands(Model model) {
        model.addAttribute("brands", catalog.brands());
        return "admin/catalog";
    }

    @GetMapping("/brands/{brandId}")
    String brand(@PathVariable UUID brandId, Model model) {
        model.addAttribute("brand", catalog.brand(brandId));
        return "admin/brand";
    }

    @PostMapping("/brands/{brandId}/families")
    String addFamily(@PathVariable UUID brandId, @RequestParam String name, Authentication auth, RedirectAttributes flash) {
        try {
            UUID id = catalog.createFamily(brandId, name);
            log(auth, "CATALOG_FAMILY_CREATED", "product_family", id, Map.of("brandId", brandId.toString(), "name", name));
            flash.addFlashAttribute("notice", "Family added");
        } catch (ApiException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/catalog/brands/" + brandId;
    }

    @PostMapping("/families/{familyId}/models")
    String addModel(@PathVariable UUID familyId, @RequestParam UUID brandId, @RequestParam String name,
                    @RequestParam(required = false) String generation, @RequestParam(required = false) String variant,
                    Authentication auth, RedirectAttributes flash) {
        try {
            UUID id = catalog.createModel(familyId, name, generation, variant);
            log(auth, "CATALOG_MODEL_CREATED", "model", id, Map.of("familyId", familyId.toString(), "name", name));
            flash.addFlashAttribute("notice", "Model added as UNVERIFIED. Fill in its details.");
            return "redirect:/admin/catalog/models/" + id;
        } catch (ApiException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/catalog/brands/" + brandId;
        }
    }

    @GetMapping("/models/{modelId}")
    String model(@PathVariable UUID modelId, Model model) {
        ModelDetail detail = catalog.model(modelId);
        model.addAttribute("model", detail);
        model.addAttribute("parts", PartType.values());
        model.addAttribute("confidences", CompatConfidence.values());
        model.addAttribute("mergeTargets", catalog.activeModelsOfBrand(detail.brandId()).stream()
                .filter(m -> !m.id().equals(modelId)).toList());
        return "admin/model";
    }

    @PostMapping("/models/{modelId}")
    String updateModel(@PathVariable UUID modelId,
                       @RequestParam String name,
                       @RequestParam(required = false) String generation,
                       @RequestParam(required = false) String variant,
                       @RequestParam CompatConfidence confidence,
                       @RequestParam(name = "parts", required = false) List<PartType> parts,
                       @RequestParam(required = false) String photoUrl,
                       @RequestParam(required = false) String stepsEn,
                       @RequestParam(required = false) String stepsHi,
                       @RequestParam(required = false) String stepsKn,
                       Authentication auth, RedirectAttributes flash) {
        Set<PartType> partSet = parts == null || parts.isEmpty() ? EnumSet.noneOf(PartType.class) : EnumSet.copyOf(parts);
        Map<String, List<String>> steps = new LinkedHashMap<>();
        steps.put("en", lines(stepsEn));
        steps.put("hi", lines(stepsHi));
        steps.put("kn", lines(stepsKn));
        try {
            catalog.updateModel(modelId, new ModelUpdate(name, generation, variant, confidence, partSet, steps, photoUrl));
            log(auth, "CATALOG_MODEL_UPDATED", "model", modelId,
                    Map.of("name", name, "confidence", confidence.name(), "parts", partSet.toString()));
            flash.addFlashAttribute("notice", "Model saved");
        } catch (ApiException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/catalog/models/" + modelId;
    }

    @PostMapping("/models/{modelId}/numbers")
    String addModelNumber(@PathVariable UUID modelId, @RequestParam String modelNumber,
                          Authentication auth, RedirectAttributes flash) {
        try {
            UUID id = catalog.addModelNumber(modelId, modelNumber);
            log(auth, "CATALOG_MODEL_NUMBER_ADDED", "model", modelId,
                    Map.of("modelNumberId", id.toString(), "modelNumber", modelNumber.strip().toUpperCase()));
            flash.addFlashAttribute("notice", "Model number added");
        } catch (ApiException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/catalog/models/" + modelId;
    }

    @PostMapping("/models/{modelId}/numbers/{numberId}/delete")
    String removeModelNumber(@PathVariable UUID modelId, @PathVariable UUID numberId,
                             Authentication auth, RedirectAttributes flash) {
        catalog.removeModelNumber(modelId, numberId);
        log(auth, "CATALOG_MODEL_NUMBER_REMOVED", "model", modelId, Map.of("modelNumberId", numberId.toString()));
        flash.addFlashAttribute("notice", "Model number removed");
        return "redirect:/admin/catalog/models/" + modelId;
    }

    @PostMapping("/models/{modelId}/merge")
    String merge(@PathVariable UUID modelId, @RequestParam UUID intoModelId,
                 @RequestParam(required = false) String reason, Authentication auth, RedirectAttributes flash) {
        try {
            catalog.merge(modelId, intoModelId);
            audit.record(adminId(auth), "CATALOG_MODEL_MERGED", "model", modelId.toString(),
                    reason == null || reason.isBlank() ? null : reason.strip(),
                    Map.of("intoModelId", intoModelId.toString()));
            flash.addFlashAttribute("notice", "Merged. Model numbers moved to this model.");
            return "redirect:/admin/catalog/models/" + intoModelId;
        } catch (ApiException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/catalog/models/" + modelId;
        }
    }

    private void log(Authentication auth, String action, String targetType, UUID targetId, Map<String, ?> details) {
        audit.record(adminId(auth), action, targetType, targetId.toString(), null, details);
    }

    private UUID adminId(Authentication auth) {
        return users.byUsername(auth.getName()).orElseThrow().id();
    }

    private static List<String> lines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.split("\\R")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }
}
