package com.businessplatform.einvoice.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** How each product goes on a receipt: taxed, exempt or unaffected, and whether it is a plastic bag. */
@Service
public class ProductTaxUseCases {

    private final EInvoiceStore store;

    public ProductTaxUseCases(EInvoiceStore store) {
        this.store = store;
    }

    /** {@code invoicing} says whether the business has the paid extra, so screens show tax details only to those who invoice. */
    public record ProductTaxView(TaxTreatment treatment, Integer rateBasisPoints, boolean plasticBag, boolean invoicing) {}

    /** What may be changed; whether the business invoices is not one of them. */
    public record ProductTaxChange(TaxTreatment treatment, Integer rateBasisPoints, boolean plasticBag) {}

    /** How a product is taxed is product data: open to whoever manages products, with or without the paid extra. */
    public ProductTaxView productTax(AccessContext context, UUID productId) {
        requireProducts(context);
        var tax = store.productTax(context.businessId(), productId).orElseThrow(DomainException::notFound);
        return new ProductTaxView(tax.treatment(), tax.rateBasisPoints(), tax.plasticBag(), store.extraEnabled(context.businessId()));
    }

    /**
     * Exempt and unaffected goods carry no IGV, so they cannot have a rate or be a bag. A rate of its own is only for a
     * product taxed differently from the rest of the business; empty means the business rate.
     */
    public ProductTaxView changeProductTax(AccessContext context, UUID productId, ProductTaxChange requested) {
        requireProducts(context);
        var treatment = requested.treatment() == null ? TaxTreatment.TAXED : requested.treatment();
        var rate = requested.rateBasisPoints();
        if (treatment != TaxTreatment.TAXED && (rate != null || requested.plasticBag())) {
            throw invalid("INVALID_PRODUCT_TAX", "Un producto exonerado o inafecto no lleva tasa de IGV ni impuesto a las bolsas.");
        }
        if (rate != null && (rate < 1 || rate > 10_000)) {
            throw invalid("INVALID_TAX_RATE", "La tasa debe estar entre 0.01 % y 100 %.");
        }
        store.productTax(context.businessId(), productId).orElseThrow(DomainException::notFound);
        store.saveProductTax(context.businessId(), productId, treatment, rate, requested.plasticBag(), context.personId());
        return new ProductTaxView(treatment, rate, requested.plasticBag(), store.extraEnabled(context.businessId()));
    }

    private static void requireProducts(AccessContext context) {
        if (!context.owner() && !context.has(Permission.PRODUCT_MANAGE)) {
            throw DomainException.forbidden();
        }
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
