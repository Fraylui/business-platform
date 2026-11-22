package com.businessplatform.einvoice.adapter.in;

import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.ElectronicReceipts;
import com.businessplatform.einvoice.ElectronicReceipts.Availability;
import com.businessplatform.einvoice.application.EInvoiceSetupUseCases;
import com.businessplatform.einvoice.application.EInvoiceSetupUseCases.InvoicingCredential;
import com.businessplatform.einvoice.application.EInvoiceSetupUseCases.InvoicingSetup;
import com.businessplatform.einvoice.application.EInvoiceSetupUseCases.Proof;
import com.businessplatform.einvoice.application.EInvoiceSetupUseCases.SunatTestResult;
import com.businessplatform.einvoice.application.ProductTaxUseCases;
import com.businessplatform.einvoice.application.ProductTaxUseCases.ProductTaxChange;
import com.businessplatform.einvoice.application.ProductTaxUseCases.ProductTaxView;
import com.businessplatform.einvoice.application.ReceiptQueries;
import com.businessplatform.einvoice.application.port.EInvoiceStore.ReceiptRow;
import com.businessplatform.einvoice.application.port.EInvoiceStore.TaxProfile;
import com.businessplatform.einvoice.domain.EInvoiceModels.IgvPlan;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxRegime;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Electronic invoicing, how products go on a receipt, and what the counter may issue. Secrets go in and never come back out. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class EInvoiceController {

    private final BusinessAccess access;
    private final EInvoiceSetupUseCases setup;
    private final ProductTaxUseCases productTaxes;
    private final ReceiptQueries queries;
    private final ElectronicReceipts receipts;

    EInvoiceController(BusinessAccess access, EInvoiceSetupUseCases setup, ProductTaxUseCases productTaxes, ReceiptQueries queries,
                       ElectronicReceipts receipts) {
        this.access = access;
        this.setup = setup;
        this.productTaxes = productTaxes;
        this.queries = queries;
        this.receipts = receipts;
    }

    record ProfileRequest(@NotNull TaxRegime regime, @Size(max = 11) String ruc, @Size(max = 200) String legalName, @Size(max = 200) String tradeName,
                          @Size(max = 200) String address, @Size(max = 6) String ubigeo, @NotBlank @Size(max = 10) String defaultDocument,
                          IgvPlan igvPlan, Integer creditDays) {}

    /** The person's own password again, and a code when they use two steps: asked before any secret changes. */
    record ProofRequest(@NotBlank @Size(max = 128) String password, @Size(max = 40) String code) {

        Proof toProof() {
            return new Proof(password, code);
        }
    }

    /** The certificate file travels as base64 inside JSON: small (at most 64 KB) and over the same protected channel as the rest. */
    record CertificateRequest(@NotBlank @Size(max = 90_000) String fileBase64, @Size(max = 100) String password, @NotNull @Valid ProofRequest proof) {}

    record SolRequest(@NotBlank @Size(max = 20) String user, @NotBlank @Size(max = 100) String password, @NotNull @Valid ProofRequest proof) {}

    record ProductTaxRequest(TaxTreatment treatment, Integer rateBasisPoints, Boolean plasticBag) {}

    @GetMapping("/einvoice/setup")
    InvoicingSetup view(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return setup.view(access.enter(person, businessId));
    }

    @PutMapping("/einvoice/profile")
    InvoicingSetup saveProfile(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody ProfileRequest request) {
        var context = access.enter(person, businessId);
        setup.saveProfile(context, new TaxProfile(request.regime(), request.ruc(), request.legalName(), request.tradeName(), request.address(),
                request.ubigeo(), request.defaultDocument(), request.igvPlan(),
                request.creditDays() == null ? 0 : request.creditDays()));
        return setup.view(context);
    }

    @PutMapping("/einvoice/certificate")
    InvoicingCredential saveCertificate(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId,
                                        @Valid @RequestBody CertificateRequest request) {
        byte[] file;
        try {
            file = Base64.getDecoder().decode(request.fileBase64().strip());
        } catch (IllegalArgumentException exception) {
            throw new DomainException(DomainException.Kind.UNPROCESSABLE, "CERTIFICATE_UNUSABLE", "No pudimos leer el archivo. Súbelo otra vez.");
        }
        return setup.uploadCertificate(access.enter(person, businessId), file, request.password(), request.proof().toProof());
    }

    @PutMapping("/einvoice/sol")
    InvoicingCredential saveSol(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody SolRequest request) {
        return setup.saveSol(access.enter(person, businessId), request.user(), request.password(), request.proof().toProof());
    }

    @PostMapping("/einvoice/test")
    SunatTestResult test(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return setup.testConnection(access.enter(person, businessId));
    }

    @PostMapping("/einvoice/go-live")
    InvoicingSetup goLive(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return setup.goLive(access.enter(person, businessId));
    }

    @GetMapping("/products/{productId}/tax")
    ProductTaxView productTax(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return productTaxes.productTax(access.enter(person, businessId), productId);
    }

    @PutMapping("/products/{productId}/tax")
    ProductTaxView changeProductTax(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId,
                                    @Valid @RequestBody ProductTaxRequest request) {
        return productTaxes.changeProductTax(access.enter(person, businessId), productId,
                new ProductTaxChange(request.treatment(), request.rateBasisPoints(), Boolean.TRUE.equals(request.plasticBag())));
    }

    @GetMapping("/branches/{branchId}/einvoice/receipts")
    List<ReceiptRow> receipts(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return queries.receiptsOfDay(access.enter(person, businessId), branchId, day);
    }

    @GetMapping("/einvoice/receipts/{receiptId}/xml")
    ResponseEntity<byte[]> xml(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID receiptId) {
        return file(queries.download(access.enter(person, businessId), receiptId, false));
    }

    @GetMapping("/einvoice/receipts/{receiptId}/constancy")
    ResponseEntity<byte[]> constancy(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID receiptId) {
        return file(queries.download(access.enter(person, businessId), receiptId, true));
    }

    private static ResponseEntity<byte[]> file(ReceiptQueries.ReceiptFile download) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(download.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(download.content());
    }

    @GetMapping("/branches/{branchId}/einvoice/availability")
    Availability availability(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        var context = access.enter(person, businessId);
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        return receipts.availability(businessId, branchId);
    }
}
