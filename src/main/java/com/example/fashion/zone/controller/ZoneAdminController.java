package com.example.fashion.zone.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.zone.domain.ZoneTagRule;
import com.example.fashion.zone.service.ZoneService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * ADMIN 维护分区：CRUD、启停、分区↔标签映射。商家侧零改动，仍只打商品标签。
 */
@RestController
@RequestMapping("/api/admin/zones")
@RequireAuth(Role.ADMIN)
public class ZoneAdminController {

    private final ZoneService zoneService;

    public ZoneAdminController(ZoneService zoneService) {
        this.zoneService = zoneService;
    }

    public record ZoneReq(@NotBlank @Size(max = 40) String name,
                          @Size(max = 255) String description,
                          @Min(0) @Max(9999) Integer sortOrder) {
    }

    public record StatusReq(@NotBlank @Pattern(regexp = "^(?i)(ENABLED|DISABLED)$",
            message = "分区状态只能是 ENABLED 或 DISABLED") String status) {
    }

    public record TagsReq(@Size(max = 50) List<@Valid ZoneTagRule> rules) {
    }

    @GetMapping
    public R<List<Map<String, Object>>> list() {
        return R.ok(zoneService.list(true, null));
    }

    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody ZoneReq req) {
        return R.ok(zoneService.create(req.name(), req.description(), req.sortOrder()));
    }

    @PutMapping("/{id}")
    public R<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody ZoneReq req) {
        return R.ok(zoneService.update(id, req.name(), req.description(), req.sortOrder()));
    }

    @PostMapping("/{id}/status")
    public R<Map<String, Object>> status(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        return R.ok(Map.of("changed", zoneService.changeStatus(id, req.status())));
    }

    @DeleteMapping("/{id}")
    public R<Map<String, Object>> delete(@PathVariable Long id) {
        return R.ok(Map.of("deleted", zoneService.delete(id)));
    }

    @PutMapping("/{id}/tags")
    public R<List<Map<String, Object>>> configureTags(@PathVariable Long id, @Valid @RequestBody TagsReq req) {
        return R.ok(zoneService.configureTags(id, req == null ? List.of() : req.rules()));
    }
}
