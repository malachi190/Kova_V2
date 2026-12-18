package com.kova.admin.api;

import com.kova.admin.application.Reconciliation;
import com.kova.admin.application.Reconciliation.Run;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/reconciliation")
@SecurityRequirement(name = "bearer")
@Tag(name = "Admin: reconciliation")
class ReconciliationController {

    private final Reconciliation reconciliation;

    ReconciliationController(Reconciliation reconciliation) {
        this.reconciliation = reconciliation;
    }

    @GetMapping
    @Operation(summary = "The latest 30 nightly money checks.")
    List<Run> recent() {
        return reconciliation.recent(30);
    }

    @PostMapping("/run")
    @Operation(summary = "Run the check now, for a Lagos day (default: today so far).")
    Run run(@RequestParam @Nullable LocalDate day) {
        return reconciliation.run(day == null ? reconciliation.today() : day);
    }
}
