package com.dayflow.zero.system.api;

import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.Category;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/settings")
public class SettingsController {

    public record ResetRequest(String category) {}

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public ApplicationSettings getAllSettings() {
        return settingsService.getAllSettings();
    }

    @GetMapping("/{category}")
    public Object getCategory(@PathVariable String category) {
        return settingsService.getCategory(Category.fromSlug(category));
    }

    @PatchMapping("/{category}")
    public Object patchCategory(
            @PathVariable String category,
            @RequestBody JsonNode patch) {
        return settingsService.patchCategory(Category.fromSlug(category), patch);
    }

    @PostMapping("/reset")
    public SettingsService.ResetResult reset(@RequestBody(required = false) ResetRequest request) {
        Category target = (request != null && request.category() != null && !request.category().isBlank())
                ? Category.fromSlug(request.category())
                : null;
        return settingsService.reset(target);
    }
}
