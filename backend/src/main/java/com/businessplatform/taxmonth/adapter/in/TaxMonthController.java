package com.businessplatform.taxmonth.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.taxmonth.application.TaxMonthUseCases;
import com.businessplatform.taxmonth.application.TaxMonthUseCases.TaxMonth;
import com.businessplatform.team.BusinessAccess;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Your month with SUNAT. Without a month, the previous one: the month that is declared now. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class TaxMonthController {

    private final BusinessAccess access;
    private final TaxMonthUseCases months;

    TaxMonthController(BusinessAccess access, TaxMonthUseCases months) {
        this.access = access;
        this.months = months;
    }

    @GetMapping("/tax-month")
    TaxMonth month(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId,
                   @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return months.month(access.enter(person, businessId), month);
    }

    @PostMapping("/tax-month/sunat-check")
    TaxMonthUseCases.SunatCheck compare(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId,
                                        @RequestBody TaxMonthUseCases.SunatCheckRequest request) {
        return months.compareWithSunat(access.enter(person, businessId), request);
    }
}
