package com.businessplatform.report.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.report.application.ReportUseCases;
import com.businessplatform.report.application.ReportUseCases.Download;
import com.businessplatform.report.domain.ReportModels.ReportIdleProduct;
import com.businessplatform.report.domain.ReportModels.ReportLosses;
import com.businessplatform.report.domain.ReportModels.ReportPersonAmount;
import com.businessplatform.report.domain.ReportModels.ReportProductAmount;
import com.businessplatform.report.domain.ReportModels.ReportSummary;
import com.businessplatform.report.domain.ReportModels.ReportTimeline;
import com.businessplatform.report.domain.ReportModels.ReportWaiter;
import com.businessplatform.team.BusinessAccess;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses/{businessId}/branches/{branchId}/reports")
class ReportController {

    private final BusinessAccess access;
    private final ReportUseCases reports;

    ReportController(BusinessAccess access, ReportUseCases reports) {
        this.access = access;
        this.reports = reports;
    }

    @GetMapping("/summary")
    ReportSummary summary(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.summary(access.enter(person, businessId), branchId, from, to);
    }

    @GetMapping("/timeline")
    ReportTimeline timeline(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.timeline(access.enter(person, businessId), branchId, from, to);
    }

    @GetMapping("/top-products")
    List<ReportProductAmount> topProducts(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.topProducts(access.enter(person, businessId), branchId, from, to);
    }

    @GetMapping("/people")
    List<ReportPersonAmount> people(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.people(access.enter(person, businessId), branchId, from, to);
    }

    @GetMapping("/waiters")
    List<ReportWaiter> waiters(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.waiters(access.enter(person, businessId), branchId, from, to);
    }

    @GetMapping("/losses")
    ReportLosses losses(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.losses(access.enter(person, businessId), branchId, from, to);
    }

    @GetMapping("/idle-products")
    List<ReportIdleProduct> idleProducts(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId, @RequestParam(defaultValue = "30") int days) {
        return reports.idleProducts(access.enter(person, businessId), branchId, days);
    }

    @GetMapping("/sales/file")
    ResponseEntity<byte[]> salesFile(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return file(reports.salesFile(access.enter(person, businessId), branchId, from, to));
    }

    @GetMapping("/top-products/file")
    ResponseEntity<byte[]> topProductsFile(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return file(reports.topProductsFile(access.enter(person, businessId), branchId, from, to));
    }

    private static ResponseEntity<byte[]> file(Download download) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv;charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"%s\"".formatted(download.fileName()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(download.content());
    }
}
