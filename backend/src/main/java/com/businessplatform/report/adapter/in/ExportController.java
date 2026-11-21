package com.businessplatform.report.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.report.application.ExportUseCases;
import com.businessplatform.team.BusinessAccess;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** One download with what the business recorded, written while it is read. */
@RestController
class ExportController {

    private final BusinessAccess access;
    private final ExportUseCases exports;

    ExportController(BusinessAccess access, ExportUseCases exports) {
        this.access = access;
        this.exports = exports;
    }

    @GetMapping("/api/v1/businesses/{businessId}/export")
    ResponseEntity<StreamingResponseBody> everything(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        var context = access.enter(person, businessId);
        var fileName = exports.fileNameFor(context);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "application/zip")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"%s\"".formatted(fileName))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(out -> exports.write(businessId, out));
    }
}
