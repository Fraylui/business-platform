package com.businessplatform.sales.adapter.in;

import com.businessplatform.apikey.ApiClient;
import com.businessplatform.apikey.ApiScope;
import com.businessplatform.sales.application.SaleUseCases;
import com.businessplatform.sales.application.port.SaleStore.BranchName;
import com.businessplatform.sales.domain.SaleModels.DaySales;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Branches and each day's sales for another system holding a key with SALES_READ, such as an accountant's. */
@RestController
@RequestMapping("/api/public/v1")
class PublicSalesController {

    private final SaleUseCases sales;

    PublicSalesController(SaleUseCases sales) {
        this.sales = sales;
    }

    @GetMapping("/branches")
    List<BranchName> branches(@AuthenticationPrincipal ApiClient client) {
        client.require(ApiScope.SALES_READ);
        return sales.branches(client.asContext());
    }

    @GetMapping("/branches/{branchId}/sales")
    DaySales daySales(
            @AuthenticationPrincipal ApiClient client,
            @PathVariable UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        client.require(ApiScope.SALES_READ);
        return sales.daySales(client.asContext(), branchId, day);
    }
}
