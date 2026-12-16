package com.kova.admin.api;

import com.kova.admin.application.AuditLogQuery;
import com.kova.admin.application.AuditLogQuery.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/audit-log")
@Tag(name = "Admin")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
class AuditLogController {

    private final AuditLogQuery query;

    AuditLogController(AuditLogQuery query) {
        this.query = query;
    }

    @GetMapping
    @Operation(summary = "Audit log, newest first. Pass nextCursor back as cursor for the next page.")
    Page list(@RequestParam(required = false) @Nullable UUID cursor,
              @RequestParam(required = false) @Nullable String targetType,
              @RequestParam(required = false) @Nullable String targetId,
              @RequestParam(defaultValue = "50") int limit) {
        return query.page(cursor, targetType, targetId, limit);
    }
}
