package com.businessplatform.inventory.adapter.in;

import com.businessplatform.apikey.ApiClient;
import com.businessplatform.apikey.ApiScope;
import com.businessplatform.inventory.application.ProductUseCases;
import com.businessplatform.inventory.domain.InventoryModels.ProductPage;
import com.businessplatform.inventory.domain.InventoryModels.ProductQuery;
import com.businessplatform.inventory.domain.InventoryModels.ProductSort;
import com.businessplatform.inventory.domain.InventoryModels.ProductStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Products for another system holding a key with PRODUCTS_READ: names, prices and stock, never costs. */
@RestController
@RequestMapping("/api/public/v1")
class PublicProductController {

    private final ProductUseCases products;

    PublicProductController(ProductUseCases products) {
        this.products = products;
    }

    @GetMapping("/products")
    ProductPage products(
            @AuthenticationPrincipal ApiClient client,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        client.require(ApiScope.PRODUCTS_READ);
        return products.search(client.asContext(), new ProductQuery(search, ProductStatus.ACTIVE, null, ProductSort.NAME, cursor, limit));
    }
}
