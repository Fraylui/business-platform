package com.businessplatform.sales.domain;

import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import com.businessplatform.einvoice.ElectronicReceipts;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The vocabulary of a sale. Quantities are thousandths of a presentation and money is in cents. */
public final class SaleModels {

    private SaleModels() {}

    public enum PaymentMethod {
        CASH,
        YAPE,
        PLIN,
        TRANSFER,
        CARD
    }

    /** Something sold before it was registered. Its price is whatever the seller typed. */
    public record MiscItem(String name, long priceCents) {}

    /**
     * {@code seenPriceCents} is the list price on screen. {@code unitPriceCents} is only sent for a discount. A line
     * carries either a product or a {@link MiscItem}, never both.
     */
    public record LineRequest(
            UUID productId,
            UUID variantId,
            UUID presentationId,
            long quantity,
            Long seenPriceCents,
            Long unitPriceCents,
            List<String> serials,
            boolean prescriptionVerified,
            UUID attendedBy,
            MiscItem misc) {}

    /**
     * Without {@code tenderedCents}, cash is taken as the exact amount. A wallet payment stays waiting for review
     * unless the person saw it arrive on the receiving phone.
     */
    public record SalePayment(PaymentMethod method, Long tenderedCents, boolean walletConfirmed) {}

    /** The part of the total a customer owes. The rest is paid with {@link SalePayment}. */
    public record CreditRequest(UUID customerId, long amountCents) {}

    /** {@code customerId} names who the sale is for: their kind of customer sets the price, and credit and receipt default to them. */
    public record SaleRequest(
            UUID branchId, List<LineRequest> lines, SalePayment payment, CreditRequest credit, OfflineOrigin offline, ReceiptChoice receipt, UUID customerId,
            UUID quoteId) {

        public SaleRequest(UUID branchId, List<LineRequest> lines, SalePayment payment, CreditRequest credit, OfflineOrigin offline, ReceiptChoice receipt) {
            this(branchId, lines, payment, credit, offline, receipt, null, null);
        }
    }

    /** The electronic document the buyer asked for. Without it the sale gives only the internal ticket. */
    public record ReceiptChoice(ElectronicReceipts.Kind kind, ElectronicReceipts.Buyer buyer, UUID customerId) {

        public ReceiptChoice(ElectronicReceipts.Kind kind, ElectronicReceipts.Buyer buyer) {
            this(kind, buyer, null);
        }
    }

    /** A sale made on a device without internet: the reference on its ticket and when it really happened. */
    public record OfflineOrigin(String ref, Instant soldAt) {}

    /** What was lent in this sale, and what the customer owed right after it. */
    public record SaleCreditView(UUID customerId, String customerName, long amountCents, long balanceAfterCents) {}

    public record SaleLineView(
            UUID id,
            UUID productId,
            String productName,
            String variantName,
            String presentationName,
            long quantity,
            long listPriceCents,
            long unitPriceCents,
            long totalCents,
            long shortageQuantity,
            List<String> serials,
            UUID attendedBy,
            String attendedByName,
            boolean unregistered,
            long normalPriceCents,
            PriceSource priceSource) {}

    /** A miscellaneous item waiting for someone to register it as a product or decide not to. */
    public record UnregisteredItem(
            UUID lineId, UUID saleId, String saleCode, Instant soldAt, String soldByName, String name, long quantity, long unitPriceCents) {}

    public record SalePaymentView(PaymentMethod method, long amountCents, Long tenderedCents, long changeCents, boolean walletConfirmed) {}

    /** A wallet payment nobody has confirmed yet. */
    public record WalletPending(UUID saleId, String code, Instant soldAt, String soldByName, PaymentMethod method, long amountCents) {}

    public record SaleDetail(
            UUID id,
            long number,
            String code,
            Instant soldAt,
            UUID branchId,
            UUID soldBy,
            String soldByName,
            long subtotalCents,
            long discountCents,
            long totalCents,
            SalePaymentView payment,
            List<SaleLineView> lines,
            SaleCreditView credit,
            boolean voided,
            long returnedCents,
            List<ReturnView> returns,
            String offlineRef,
            boolean priceChanged,
            ElectronicReceipts.IssuedReceipt receipt) {

        public SaleDetail withReceipt(ElectronicReceipts.IssuedReceipt issued) {
            return new SaleDetail(id, number, code, soldAt, branchId, soldBy, soldByName, subtotalCents, discountCents, totalCents, payment, lines,
                    credit, voided, returnedCents, returns, offlineRef, priceChanged, issued);
        }
    }

    /** A void undoes a whole sale the same day; a return takes back some lines later. */
    public enum ReturnKind {
        VOID,
        RETURN
    }

    /** Back on the shelf to be sold again, or damaged and kept out of stock. */
    public enum ReturnDestination {
        SHELF,
        DAMAGED
    }

    /** {@code quantity} is in thousandths of the presentation sold. Serials say which units came back. */
    public record ReturnLineRequest(UUID saleLineId, long quantity, ReturnDestination destination, List<String> serials) {}

    /** Without a method, money goes back the way the sale was paid. */
    public record ReturnRequest(String reason, List<ReturnLineRequest> lines, PaymentMethod refundMethod) {}

    public record ReturnLineView(UUID id, UUID saleLineId, String productName, long quantity, long amountCents, ReturnDestination destination, List<String> serials) {}

    /** {@code creditCents} came off the customer's debt and {@code refundCents} was given back by {@code refundMethod}. */
    public record ReturnView(
            UUID id,
            String code,
            ReturnKind kind,
            String reason,
            long totalCents,
            long creditCents,
            long refundCents,
            PaymentMethod refundMethod,
            Instant recordedAt,
            String recordedByName,
            List<ReturnLineView> lines) {}

    /** One sale in the day's list. */
    public record SaleRow(
            UUID id, String code, Instant soldAt, String soldByName, PaymentMethod method, long totalCents, boolean walletConfirmed, int lineCount,
            String firstProductName, boolean voided, long returnedCents, boolean fromLayaway, String offlineRef, boolean priceChanged) {}

    public record SaleMethodTotal(PaymentMethod method, long amountCents) {}

    /**
     * Small sales are those of up to S/ 5, which the Nuevo RUS lets a business group in one daily receipt. Gross profit is
     * only shown to those who can see costs, and it leaves out misc items because their cost is unknown. {@code creditCents} is
     * what was lent in these sales and {@code collectedCents} what customers paid of their debts.
     */
    public record DaySummary(
            long count,
            long totalCents,
            List<SaleMethodTotal> byMethod,
            long smallSalesCount,
            long smallSalesCents,
            long miscCents,
            Long grossProfitCents,
            long creditCents,
            long collectedCents,
            long returnsCents) {}

    /**
     * {@code onlyMine} says the list was limited to the sales of the person asking. {@code summary} is missing for whoever
     * cannot see the money, so the totals never reveal what a blind cash count should find.
     */
    public record DaySales(LocalDate day, boolean onlyMine, DaySummary summary, List<SaleRow> sales) {}

    /** Sold beyond the registered stock, waiting for someone to review it. {@code quantity} is in thousandths of the base unit. */
    public record ShortageView(
            UUID id, UUID productId, String productName, String variantName, String unit, long quantity, Instant createdAt, String saleCode) {}

    /** {@code quoteValidDays} is how many days a new quote keeps its prices. */
    public record SaleSettings(boolean allowSaleWithoutStock, PaymentMethod defaultPaymentMethod, boolean allowOfflineSale, int quoteValidDays) {}

    public record CatalogFilter(UUID branchId, String text, String lineName, String brand, boolean everything) {

        public boolean showsFrequent() {
            return !everything && blank(text) && blank(lineName) && blank(brand);
        }

        private static boolean blank(String value) {
            return value == null || value.isBlank();
        }
    }
}
