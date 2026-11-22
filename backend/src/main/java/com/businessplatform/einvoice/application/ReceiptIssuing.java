package com.businessplatform.einvoice.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.common.DomainException;
import com.businessplatform.einvoice.ElectronicReceipts;
import com.businessplatform.einvoice.application.port.EInvoiceStore.NewReceipt;
import com.businessplatform.einvoice.application.port.EInvoiceStore.StoredReceipt;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.ReceiptSigner;
import com.businessplatform.einvoice.application.port.UblWriter;
import com.businessplatform.einvoice.domain.EInvoiceModels.DocumentType;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineInput;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxRegime;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.EInvoiceModels;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import com.businessplatform.tenancy.SecretSealer;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Issues a receipt inside the caller's transaction: takes the next number, writes the UBL, signs it and keeps it.
 * Signing needs no network, so a counter never waits for the tax office; sending happens later, after the commit.
 */
@Service
public class ReceiptIssuing implements ElectronicReceipts {


    private final EInvoiceStore store;
    private final UblWriter writer;
    private final ReceiptSigner signer;
    private final SecretSealer sealer;
    private final Clock clock;
    private final ReceiptDispatcher dispatcher;
    private final BusinessSigning signing;
    private final OwnerNotices notices;

    public ReceiptIssuing(EInvoiceStore store, UblWriter writer, ReceiptSigner signer, SecretSealer sealer, Clock clock, ReceiptDispatcher dispatcher,
                          BusinessSigning signing, OwnerNotices notices) {
        this.signing = signing;
        this.notices = notices;
        this.dispatcher = dispatcher;
        this.store = store;
        this.writer = writer;
        this.signer = signer;
        this.sealer = sealer;
        this.clock = clock;
    }

    @Override
    public Availability availability(UUID businessId, UUID branchId) {
        if (!store.extraEnabled(businessId)) {
            return Availability.off();
        }
        var blocked = blockedReason(businessId);
        if (blocked != null) {
            return new Availability(true, false, false, "TICKET", blocked);
        }
        var profile = store.profile(businessId);
        return new Availability(true, profile.regime().allows(ReceiptKind.RECEIPT), profile.regime().allows(ReceiptKind.INVOICE),
                profile.defaultDocument(), null);
    }

    @Override
    public IssuedReceipt issue(UUID businessId, IssueRequest request) {
        if (!store.extraEnabled(businessId)) {
            throw new DomainException(DomainException.Kind.FORBIDDEN, "EXTRA_REQUIRED", "La facturación electrónica es un extra. Actívala en tu plan para usarla.");
        }
        var blocked = blockedReason(businessId);
        if (blocked != null) {
            throw new DomainException(DomainException.Kind.CONFLICT, "EINVOICE_NOT_READY", blocked);
        }
        var profile = store.profile(businessId);
        var kind = ReceiptKind.valueOf(request.kind().name());
        var correction = kind == ReceiptKind.CREDIT_NOTE ? correctionFor(businessId, request) : null;
        if (!profile.regime().allows(correction == null ? kind : correction.correctedKind())) {
            throw new DomainException(DomainException.Kind.UNPROCESSABLE, "REGIME_FORBIDS", profile.regime() == TaxRegime.NRUS
                    ? "En el Nuevo RUS solo se emiten boletas. Para dar factura, el negocio debe cambiar de régimen."
                    : "Este régimen no permite emitir ese comprobante.");
        }

        var taxes = store.productTaxes(businessId, request.lines().stream().map(Line::productId).filter(Objects::nonNull).toList());
        var issueDay = (request.issuedAt() == null ? clock.instant() : request.issuedAt()).atZone(EInvoiceSetupUseCases.BUSINESS_ZONE).toLocalDate();
        var businessRate = EInvoiceRules.igvRate(profile.igvPlan(), issueDay);
        var inputs = request.lines().stream().map(line -> {
            var tax = line.productId() == null ? null : taxes.get(line.productId());
            var treatment = tax == null ? TaxTreatment.TAXED : tax.treatment();
            var rate = treatment != TaxTreatment.TAXED ? 0 : tax == null || tax.rateBasisPoints() == null ? businessRate : tax.rateBasisPoints();
            var bag = tax != null && tax.plasticBag() ? EInvoiceRules.bagTaxPerUnitCents(issueDay) : 0;
            return new LineInput(line.quantityThousandths(), line.unitPriceCents(), line.totalCents(), treatment, rate, bag);
        }).toList();
        var totals = EInvoiceRules.totals(inputs);

        // A credit note names the same buyer as the document it corrects.
        var buyer = correction != null ? correction.buyer() : buyerOf(request.buyer());
        EInvoiceRules.checkBuyer(kind, buyer, totals.payableCents());

        var letter = correction != null ? correction.correctedSeries().charAt(0) : kind.letter();
        var taken = store.nextNumber(businessId, request.branchId(), kind, letter)
                .orElseThrow(() -> new DomainException(DomainException.Kind.CONFLICT, "SERIES_MISSING", "Esta sucursal aún no tiene serie para ese comprobante. Revisa Ajustes → Facturación electrónica."));

        var issuedAt = request.issuedAt() == null ? clock.instant() : request.issuedAt();
        var local = issuedAt.atZone(EInvoiceSetupUseCases.BUSINESS_ZONE);
        var issuer = new ReceiptDocument.Issuer(profile.ruc(), profile.legalName(), profile.tradeName(), profile.address(), profile.ubigeo());
        var lines = request.lines().stream().map(line -> {
            var tax = line.productId() == null ? null : taxes.get(line.productId());
            return new ReceiptDocument.Line(tax == null ? null : tax.code(), description(line.description()), tax == null ? "NIU" : tax.unitCode());
        }).toList();
        // An invoice records the credit (SUNAT asks for it); a receipt or a note does not carry payment terms.
        var credit = kind == ReceiptKind.INVOICE && request.creditCents() > 0
                ? new ReceiptDocument.Credit(Math.min(request.creditCents(), totals.payableCents()), local.toLocalDate().plusDays(profile.creditDays()))
                : null;
        var document = new ReceiptDocument(issuer, kind, taken.series(), taken.number(), local.toLocalDate(), local.toLocalTime().withNano(0),
                buyer, lines, totals, correction == null ? null : correction.reference(), credit);

        var signed = signing.sign(businessId, writer.write(document));

        var id = UUID.randomUUID();
        store.insert(businessId, new NewReceipt(id, kind, taken.series(), taken.number(), request.sourceType(), request.sourceId(), request.branchId(),
                correction == null ? null : correction.receiptId(), issuedAt, local.toLocalDate(), buyer.documentType().code(), buyer.documentNumber(),
                buyer.name(), totals.taxedCents(), totals.exemptCents(), totals.unaffectedCents(), totals.taxCents(), totals.payableCents(),
                signed.digest(), signed.xml(), request.actorId(), totals.bagTaxCents(), totals.taxRateBasisPoints() == 0 ? null : totals.taxRateBasisPoints(),
                credit == null ? null : credit.pendingCents(), credit == null ? null : credit.dueDate()));
        // Noted outside the sale's database so the schedule finds it even if nobody opens the business again today.
        store.notePendingWork(businessId);
        // Invoices and their notes go out one by one as soon as the sale commits; receipts wait for the daily summary.
        if (kind == ReceiptKind.INVOICE || (kind == ReceiptKind.CREDIT_NOTE && letter == 'F')) {
            afterCommit(() -> dispatcher.sendSoon(businessId));
        }
        return view(profile, store.find(businessId, id).orElseThrow());
    }

    private static void afterCommit(Runnable work) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    work.run();
                }
            });
        } else {
            work.run();
        }
    }

    @Override
    public void correctionMissed(UUID businessId, IssuedReceipt receipt, String why) {
        notices.tellOwners(businessId, "Falta la nota de cr\u00e9dito de %s".formatted(receipt.code()),
                "Se devolvi\u00f3 una venta con comprobante, pero no se pudo emitir su nota: %s".formatted(why), "/ventas");
    }

    @Override
    public Optional<IssuedReceipt> forSource(UUID businessId, UUID sourceId) {
        return store.findBySource(businessId, sourceId).map(stored -> view(store.profile(businessId), stored));
    }

    /** Why the counter cannot issue right now, in words the owner can act on, or null when it can. */
    private String blockedReason(UUID businessId) {
        var profile = store.profile(businessId);
        if (profile.regime() == TaxRegime.NONE || !profile.complete()) {
            return "Completa los datos del negocio en Ajustes → Facturación electrónica.";
        }
        var credential = store.credential(businessId);
        if (!credential.hasCertificate()) {
            return "Falta subir el certificado digital en Ajustes → Facturación electrónica.";
        }
        if (credential.certificateValidUntil().isBefore(LocalDate.now(clock.withZone(EInvoiceSetupUseCases.BUSINESS_ZONE)))) {
            return "El certificado digital venció. Sube uno nuevo en Ajustes → Facturación electrónica.";
        }
        if (!credential.hasSol()) {
            return "Falta el usuario SOL secundario en Ajustes → Facturación electrónica.";
        }
        if (!"PRODUCTION".equals(credential.environment())) {
            return "Haz la prueba con SUNAT y activa la emisión real en Ajustes → Facturación electrónica.";
        }
        return null;
    }

    private record CorrectionFor(UUID receiptId, ReceiptKind correctedKind, String correctedSeries, EInvoiceModels.Buyer buyer, ReceiptDocument.Correction reference) {}

    private CorrectionFor correctionFor(UUID businessId, IssueRequest request) {
        var corrected = Optional.ofNullable(request.corrects()).flatMap(id -> store.find(businessId, id))
                .filter(found -> found.kind() != ReceiptKind.CREDIT_NOTE)
                .orElseThrow(() -> new DomainException(DomainException.Kind.UNPROCESSABLE, "NOTHING_TO_CORRECT", "La nota de crédito debe corregir una boleta o factura emitida."));
        if (!Set09.REASONS.contains(request.reasonCode())) {
            throw new DomainException(DomainException.Kind.UNPROCESSABLE, "INVALID_CREDIT_REASON", "Elige el motivo de la nota de crédito.");
        }
        var reason = request.reason() == null || request.reason().isBlank() ? Set09.describe(request.reasonCode()) : description(request.reason());
        var buyer = new EInvoiceModels.Buyer(documentType(corrected.buyerDocType()), corrected.buyerDocNumber(), corrected.buyerName());
        return new CorrectionFor(corrected.id(), corrected.kind(), corrected.series(), buyer,
                new ReceiptDocument.Correction(corrected.kind(), corrected.series(), corrected.number(), request.reasonCode(), reason));
    }

    /** Catalog 09, reduced to what a counter does: void the whole operation, take everything back, or take some items back. */
    private static final class Set09 {
        static final Set<String> REASONS = Set.of("01", "06", "07");

        static String describe(String code) {
            return switch (code) {
                case "01" -> "Anulación de la operación";
                case "06" -> "Devolución total";
                default -> "Devolución por ítem";
            };
        }
    }

    private static EInvoiceModels.Buyer buyerOf(ElectronicReceipts.Buyer buyer) {
        if (buyer == null || buyer.documentType() == null || "NONE".equals(buyer.documentType())) {
            return EInvoiceModels.Buyer.anonymous();
        }
        DocumentType type;
        try {
            type = DocumentType.valueOf(buyer.documentType());
        } catch (IllegalArgumentException exception) {
            throw new DomainException(DomainException.Kind.UNPROCESSABLE, "INVALID_DOCUMENT", "El tipo de documento no es válido.");
        }
        var number = buyer.documentNumber() == null ? null : buyer.documentNumber().strip();
        var name = buyer.name() == null ? null : buyer.name().strip().replaceAll("\\s+", " ");
        return new EInvoiceModels.Buyer(type, number, name);
    }

    private static DocumentType documentType(String code) {
        return Arrays.stream(DocumentType.values()).filter(type -> type.code().equals(code)).findFirst().orElse(DocumentType.NONE);
    }

    /** What the tax office shows: no control characters and at most 500 characters per description. */
    private static String description(String text) {
        var clean = text == null ? "" : text.replaceAll("\\p{Cntrl}", " ").strip();
        if (clean.isEmpty()) {
            clean = "Producto";
        }
        return clean.length() > 500 ? clean.substring(0, 500) : clean;
    }

    private static IssuedReceipt view(EInvoiceStore.TaxProfile profile, StoredReceipt stored) {
        var buyerType = documentType(stored.buyerDocType());
        var buyer = new ElectronicReceipts.Buyer(buyerType.name(), stored.buyerDocNumber(), stored.buyerName());
        var qr = EInvoiceRules.qrText(profile.ruc(), stored.kind(), stored.series(), stored.number(), stored.taxCents(), stored.payableCents(),
                stored.issueDay(), new EInvoiceModels.Buyer(buyerType, stored.buyerDocNumber(), stored.buyerName()), stored.digest());
        return new IssuedReceipt(stored.id(), ElectronicReceipts.Kind.valueOf(stored.kind().name()), stored.series(), stored.number(), stored.issuedAt(),
                buyer, stored.taxedCents(), stored.exemptCents(), stored.unaffectedCents(), stored.taxCents(), stored.bagTaxCents(), stored.payableCents(), stored.digest(),
                qr, stored.status(), profile.ruc(), profile.legalName(), profile.address(),
                stored.creditCents(), stored.creditDue());
    }
}
