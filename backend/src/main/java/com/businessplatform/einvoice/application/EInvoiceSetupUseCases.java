package com.businessplatform.einvoice.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.EInvoiceStore.Series;
import com.businessplatform.einvoice.application.port.EInvoiceStore.TaxProfile;
import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel;
import com.businessplatform.einvoice.application.port.ReceiptSigner;
import com.businessplatform.einvoice.application.port.UblWriter;
import com.businessplatform.einvoice.domain.EInvoiceModels.Buyer;
import com.businessplatform.einvoice.domain.EInvoiceModels.DocumentType;
import com.businessplatform.einvoice.domain.EInvoiceModels.LineInput;
import com.businessplatform.einvoice.domain.EInvoiceModels.ReceiptKind;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxTreatment;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import com.businessplatform.einvoice.domain.EInvoiceModels.TaxRegime;
import com.businessplatform.einvoice.domain.EInvoiceRules;
import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.TwoStepService;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import com.businessplatform.tenancy.SecretSealer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The owner tells the platform who the business is for the tax office and hands over what it needs to issue in its
 * name. The regime is internal control and open to every business; certificates and access belong to the paid extra.
 */
@Service
public class EInvoiceSetupUseCases {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Lima");
    private static final int MAX_CERTIFICATE_BYTES = 64 * 1024;
    private static final Set<String> DOCUMENTS = Set.of("TICKET", "RECEIPT", "ASK");

    private final EInvoiceStore store;
    private final ReceiptSigner signer;
    private final SecretSealer sealer;
    private final Clock clock;
    private final UblWriter writer;
    private final ElectronicReceiptChannel channel;
    private final IdentityService identity;
    private final TwoStepService twoStep;
    private final OwnerNotices notices;
    private final BusinessSigning signing;
    private final java.util.Map<UUID, java.time.Instant> lastTest = new java.util.concurrent.ConcurrentHashMap<>();

    public EInvoiceSetupUseCases(EInvoiceStore store, ReceiptSigner signer, SecretSealer sealer, Clock clock, UblWriter writer,
                                 ElectronicReceiptChannel channel, IdentityService identity, TwoStepService twoStep, OwnerNotices notices,
                                 BusinessSigning signing) {
        this.signing = signing;
        this.identity = identity;
        this.twoStep = twoStep;
        this.notices = notices;
        this.writer = writer;
        this.channel = channel;
        this.store = store;
        this.signer = signer;
        this.sealer = sealer;
        this.clock = clock;
    }

    /** One step of the setup guide, done or not. */
    public record InvoicingStep(String key, boolean done) {}

    public record InvoicingCredential(String environment, String solUser, boolean solSaved, String certificateSubject, LocalDate certificateValidUntil,
                                 boolean certificateExpired, boolean testedRecently) {}

    public record InvoicingSetup(boolean extraEnabled, TaxProfile profile, InvoicingCredential credential, List<Series> series, List<InvoicingStep> steps, boolean ready) {}

    public InvoicingSetup view(AccessContext context) {
        requireConfigure(context);
        var businessId = context.businessId();
        var profile = store.profile(businessId);
        var extra = store.extraEnabled(businessId);
        var credential = store.credential(businessId);
        var today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        var expired = credential.certificateValidUntil() != null && credential.certificateValidUntil().isBefore(today);
        var view = new InvoicingCredential(credential.environment(), credential.solUser(), credential.hasSol(), credential.certificateSubject(),
                credential.certificateValidUntil(), expired, credential.testedAt() != null);
        var steps = List.of(
                new InvoicingStep("PROFILE", profile.regime() != TaxRegime.NONE && profile.complete()),
                new InvoicingStep("CERTIFICATE", credential.hasCertificate() && !expired),
                new InvoicingStep("SOL", credential.hasSol()),
                new InvoicingStep("TEST", credential.testedAt() != null),
                new InvoicingStep("PRODUCTION", "PRODUCTION".equals(credential.environment())));
        var ready = extra && steps.stream().allMatch(InvoicingStep::done);
        return new InvoicingSetup(extra, profile, view, extra ? store.series(businessId) : List.of(), steps, ready);
    }

    /** The regime and the default document are internal control; the issuer data matters once the extra is on. */
    public void saveProfile(AccessContext context, TaxProfile requested) {
        requireConfigure(context);
        var regime = requested.regime() == null ? TaxRegime.NONE : requested.regime();
        var ruc = blankToNull(requested.ruc());
        if (regime == TaxRegime.NONE && ruc != null) {
            throw invalid("REGIME_REQUIRED", "Si el negocio tiene RUC, elige también su régimen.");
        }
        if (ruc != null && !EInvoiceRules.isValidRuc(ruc)) {
            throw invalid("INVALID_RUC", "El RUC no es válido. Revisa los 11 números.");
        }
        var ubigeo = blankToNull(requested.ubigeo());
        if (ubigeo != null && !ubigeo.matches("\\d{6}")) {
            throw invalid("INVALID_UBIGEO", "El ubigeo son 6 números, por ejemplo 050101 para Ayacucho, Huamanga.");
        }
        var document = requested.defaultDocument() == null ? "TICKET" : requested.defaultDocument();
        if (!DOCUMENTS.contains(document)) {
            throw invalid("INVALID_DEFAULT_DOCUMENT", "Elige ticket, boleta o preguntar en cada venta.");
        }
        var clean = new TaxProfile(regime, ruc, limited(requested.legalName(), "la razón social"), limited(requested.tradeName(), "el nombre comercial"),
                limited(requested.address(), "la dirección"), ubigeo, regime == TaxRegime.NONE ? "TICKET" : document,
                requested.igvPlan() == null ? com.businessplatform.einvoice.domain.EInvoiceModels.IgvPlan.GENERAL : requested.igvPlan());
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            store.saveProfile(businessId, clean, context.personId());
            if (store.extraEnabled(businessId)) {
                store.ensureSeries(businessId);
            }
            return null;
        });
    }

    /** The certificate is checked before it is kept: it must open with the password and still be valid. */
    public InvoicingCredential uploadCertificate(AccessContext context, byte[] pkcs12, String password, Proof proof) {
        requireConfigure(context);
        var businessId = context.businessId();
        requireExtra(businessId);
        confirm(context, proof);
        if (pkcs12 == null || pkcs12.length == 0 || pkcs12.length > MAX_CERTIFICATE_BYTES) {
            throw invalid("CERTIFICATE_UNUSABLE", "Sube el archivo .pfx o .p12 de tu certificado (hasta 64 KB).");
        }
        var secret = password == null ? "" : password;
        var facts = signer.inspect(pkcs12, secret.toCharArray());
        var today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (facts.validUntil().isBefore(today) || facts.validFrom().isAfter(today)) {
            throw invalid("CERTIFICATE_EXPIRED", "Ese certificado venció el %s. Pide uno nuevo en SUNAT.".formatted(facts.validUntil()));
        }
        store.saveCertificate(businessId,
                sealer.seal(Base64.getEncoder().encodeToString(pkcs12), certificateContext(businessId)),
                sealer.seal(secret, certificatePasswordContext(businessId)),
                facts.subject().length() > 300 ? facts.subject().substring(0, 300) : facts.subject(), facts.validUntil(), context.personId());
        notices.tellOwners(businessId, "Se cambió el certificado digital", "Si no fuiste tú, cambia tu contraseña y revisa tu equipo en Ajustes.", "/ajustes");
        return view(context).credential();
    }

    /** A secondary SOL user, created by the owner in SUNAT only for issuing. Its password is sealed and never shown again. */
    public InvoicingCredential saveSol(AccessContext context, String user, String password, Proof proof) {
        requireConfigure(context);
        var businessId = context.businessId();
        requireExtra(businessId);
        confirm(context, proof);
        var cleanUser = user == null ? "" : user.strip().toUpperCase(java.util.Locale.ROOT);
        if (!cleanUser.matches("[A-Z0-9]{3,20}")) {
            throw invalid("INVALID_SOL_USER", "El usuario SOL secundario tiene de 3 a 20 letras o números.");
        }
        if (password == null || password.isBlank() || password.length() > 100) {
            throw invalid("INVALID_SOL_PASSWORD", "Escribe la clave del usuario SOL secundario.");
        }
        store.saveSol(businessId, cleanUser, sealer.seal(password, solContext(businessId)), context.personId());
        notices.tellOwners(businessId, "Se cambió el usuario SOL de facturación", "Si no fuiste tú, cambia tu contraseña y revisa tu equipo en Ajustes.", "/ajustes");
        return view(context).credential();
    }

    public record SunatTestResult(boolean passed, String message) {}

    /**
     * Sends a sample invoice, signed with the business's own certificate, to SUNAT's test environment. It proves the
     * certificate, the business data and the road to SUNAT before a real receipt is issued. It takes no real number.
     */
    public SunatTestResult testConnection(AccessContext context) {
        requireConfigure(context);
        var businessId = context.businessId();
        requireExtra(businessId);
        // One test every 30 seconds per business, so nobody can use the platform to flood the tax office.
        var requestedAt = clock.instant();
        var previous = lastTest.put(businessId, requestedAt);
        if (previous != null && previous.plusSeconds(30).isAfter(requestedAt)) {
            throw new DomainException(Kind.TOO_MANY_REQUESTS, "TEST_TOO_SOON", "Espera unos segundos antes de volver a probar.");
        }
        var profile = store.profile(businessId);
        var credential = store.credential(businessId);
        if (profile.regime() == TaxRegime.NONE || !profile.complete() || !credential.hasCertificate()) {
            throw invalid("SETUP_INCOMPLETE", "Completa los datos del negocio y sube el certificado antes de la prueba.");
        }
        var now = clock.instant().atZone(BUSINESS_ZONE);
        var totals = EInvoiceRules.totals(List.of(new LineInput(1_000, 118, 118, TaxTreatment.TAXED, 1_800)));
        var sample = new ReceiptDocument(new ReceiptDocument.Issuer(profile.ruc(), profile.legalName(), profile.tradeName(), profile.address(), profile.ubigeo()),
                ReceiptKind.INVOICE, "F999", 1 + clock.millis() / 1000 % 99_999_998, now.toLocalDate(), now.toLocalTime().withNano(0),
                new Buyer(DocumentType.RUC, "20100070970", "Prueba de conexion"), List.of(new ReceiptDocument.Line(null, "Prueba de conexion", "NIU")),
                totals, null);
        var signed = signing.sign(businessId, writer.write(sample));
        var answer = channel.sendBill(new ElectronicReceiptChannel.Access(false, profile.ruc(), null, null), sample.fileName(), signed.xml());
        return switch (EInvoiceRules.outcome(answer.code())) {
            case ACCEPTED, OBSERVED, ALREADY_RECEIVED -> {
                store.markTested(businessId);
                yield new SunatTestResult(true, "SUNAT acept\u00f3 la prueba. Ya puedes activar la emisi\u00f3n real.");
            }
            case REJECTED -> new SunatTestResult(false, "SUNAT rechaz\u00f3 la prueba: " + (answer.description() == null ? answer.code() : answer.description()));
            case RETRY -> new SunatTestResult(false, "No pudimos comunicarnos con SUNAT. Int\u00e9ntalo en unos minutos.");
        };
    }

    /** Going live is one way: receipts issued for real are never mixed with tests again. */
    public InvoicingSetup goLive(AccessContext context) {
        requireConfigure(context);
        var businessId = context.businessId();
        requireExtra(businessId);
        var credential = store.credential(businessId);
        if (credential.testedAt() == null) {
            throw invalid("TEST_REQUIRED", "Haz primero la prueba con SUNAT.");
        }
        if (!credential.hasSol()) {
            throw invalid("SOL_REQUIRED", "Guarda el usuario SOL secundario antes de emitir de verdad.");
        }
        if (!"PRODUCTION".equals(credential.environment())) {
            store.saveEnvironment(businessId, "PRODUCTION", context.personId());
            notices.tellOwners(businessId, "Se activó la facturación electrónica", "Desde ahora las boletas y facturas se envían a SUNAT.", "/ajustes");
        }
        return view(context);
    }

    /** {@code invoicing} says whether the business has the paid extra, so screens show tax details only to those who invoice. */
    public record ProductTaxView(TaxTreatment treatment, Integer rateBasisPoints, boolean plasticBag, boolean invoicing) {}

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
    public ProductTaxView changeProductTax(AccessContext context, UUID productId, ProductTaxView requested) {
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

    /** The day's receipts of a branch, for whoever may see its sales. */
    public List<EInvoiceStore.ReceiptRow> receiptsOfDay(AccessContext context, UUID branchId, LocalDate requestedDay) {
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId()) && !context.allows(Permission.REPORT_VIEW, branchId, context.personId())) {
            throw DomainException.forbidden();
        }
        var day = requestedDay == null ? LocalDate.now(clock.withZone(BUSINESS_ZONE)) : requestedDay;
        return store.receiptsOfDay(context.businessId(), branchId, day);
    }

    private static void requireProducts(AccessContext context) {
        if (!context.owner() && !context.has(Permission.PRODUCT_MANAGE)) {
            throw DomainException.forbidden();
        }
    }

    /** The password again, and a fresh code when the person uses two steps. */
    public record Proof(String password, String code) {}

    private void confirm(AccessContext context, Proof proof) {
        identity.confirmPassword(context.personId(), proof == null ? null : proof.password());
        twoStep.confirmCode(context.personId(), proof == null ? null : proof.code());
    }

    static String certificateContext(UUID businessId) {
        return "einvoice.certificate:" + businessId;
    }

    static String certificatePasswordContext(UUID businessId) {
        return "einvoice.certificate-password:" + businessId;
    }

    static String solContext(UUID businessId) {
        return "einvoice.sol:" + businessId;
    }

    private void requireExtra(UUID businessId) {
        if (!store.extraEnabled(businessId)) {
            throw new DomainException(Kind.FORBIDDEN, "EXTRA_REQUIRED", "La facturación electrónica es un extra. Actívala en tu plan para usarla.");
        }
    }

    private static void requireConfigure(AccessContext context) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static String limited(String text, String what) {
        var clean = blankToNull(text);
        if (clean != null && clean.length() > 200) {
            throw invalid("TEXT_TOO_LONG", "Acorta " + what + " a 200 caracteres.");
        }
        return clean;
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
