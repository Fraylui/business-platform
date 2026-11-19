package com.businessplatform.alert.adapter.in;

import com.businessplatform.alert.application.AlertUseCases;
import com.businessplatform.alert.domain.AlertModels.AlertKind;
import com.businessplatform.alert.domain.AlertModels.AlertList;
import com.businessplatform.alert.domain.AlertModels.AlertSettings;
import com.businessplatform.alert.domain.AlertModels.NrusCategory;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class AlertController {

    private final BusinessAccess access;
    private final AlertUseCases alerts;

    AlertController(BusinessAccess access, AlertUseCases alerts) {
        this.access = access;
        this.alerts = alerts;
    }

    record AlertSettingsRequest(
            boolean lowStock,
            boolean expiring,
            @Min(0) @Max(365) int overdueCreditDays,
            boolean walletPending,
            @Min(0) @Max(90) int supplierDueDays,
            boolean layawayOverdue,
            boolean workOrderLate,
            NrusCategory nrusCategory,
            @Min(0) @Max(23) Integer dailySummaryHour) {}

    record AlertMuteRequest(@NotNull AlertKind kind, boolean muted) {}

    @GetMapping("/alerts")
    AlertList current(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestParam UUID branchId) {
        return alerts.current(access.enter(person, businessId), branchId);
    }

    @GetMapping("/alert-settings")
    AlertSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return alerts.settings(access.enter(person, businessId));
    }

    @PutMapping("/alert-settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeSettings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody AlertSettingsRequest request) {
        alerts.changeSettings(access.enter(person, businessId), new AlertSettings(
                request.lowStock(), request.expiring(), request.overdueCreditDays(), request.walletPending(), request.supplierDueDays(),
                request.layawayOverdue(), request.workOrderLate(), request.nrusCategory(), request.dailySummaryHour(), 0));
    }

    @PutMapping("/alert-mutes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void mute(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody AlertMuteRequest request) {
        alerts.mute(access.enter(person, businessId), request.kind(), request.muted());
    }
}
