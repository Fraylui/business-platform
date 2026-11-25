package com.businessplatform.customer.domain;

import com.businessplatform.cash.SaleCash.Method;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The vocabulary of customers. Each part of a name is kept apart, and money is in cents. */
public final class CustomerModels {

    private CustomerModels() {}

    public enum CustomerKind {
        PERSON,
        COMPANY
    }

    /** DNI for Peruvians, RUC for businesses and CE for foreign residents. */
    public enum DocumentType {
        DNI,
        RUC,
        CE
    }

    /** A person needs only first names; a company needs only its legal name. */
    public record CustomerName(String firstNames, String paternalSurname, String maternalSurname, String legalName, String tradeName) {

        public static CustomerName person(String firstNames, String paternalSurname, String maternalSurname) {
            return new CustomerName(firstNames, paternalSurname, maternalSurname, null, null);
        }

        public static CustomerName company(String legalName, String tradeName) {
            return new CustomerName(null, null, null, legalName, tradeName);
        }

        /** Built only to show it, never stored. */
        public String display() {
            if (legalName != null) {
                return tradeName == null ? legalName : tradeName + " (" + legalName + ")";
            }
            return String.join(" ", java.util.stream.Stream.of(firstNames, paternalSurname, maternalSurname).filter(java.util.Objects::nonNull).toList());
        }
    }

    /** A reversal puts back a wallet payment that never arrived. */
    public enum CreditMovementType {
        CHARGE,
        PAYMENT,
        REVERSAL,
        RETURN
    }

    /** A debt payment received at one branch. The note says who paid or why, when it helps. */
    public record PaymentDraft(UUID branchId, Method method, long amountCents, String note, boolean walletConfirmed) {}

    /** A Yape or Plin payment nobody saw arrive yet. */
    public record CreditWalletPending(
            UUID movementId, UUID customerId, String customerName, Method method, long amountCents, Instant recordedAt, String recordedByName) {}

    /** One line of a customer's account. A charge always comes from a sale; a payment always has its method. */
    public record CreditMovementView(
            UUID id,
            CreditMovementType type,
            long amountCents,
            Method method,
            UUID saleId,
            String saleCode,
            String note,
            Instant recordedAt,
            String recordedByName,
            long balanceAfterCents,
            boolean walletConfirmed) {}

    /** {@code owedSince} is when the oldest unpaid credit was given, paying older debts first. Missing when nothing is owed. */
    public record CreditStatement(UUID customerId, long balanceCents, Instant owedSince, List<CreditMovementView> movements) {}

    public record PaymentResult(UUID movementId, long balanceCents) {}

    /** A missing limit means nothing may be lent beyond what a role allows. */
    public record CustomerDraft(
            CustomerKind kind, CustomerName name, String phone, DocumentType documentType, String documentNumber, String note, Long creditLimitCents,
            String address, UUID customerTypeId) {

        public CustomerDraft(
                CustomerKind kind, CustomerName name, String phone, DocumentType documentType, String documentNumber, String note, Long creditLimitCents,
                String address) {
            this(kind, name, phone, documentType, documentNumber, note, creditLimitCents, address, null);
        }

        public CustomerDraft(
                CustomerKind kind, CustomerName name, String phone, DocumentType documentType, String documentNumber, String note, Long creditLimitCents) {
            this(kind, name, phone, documentType, documentNumber, note, creditLimitCents, null, null);
        }
    }

    public record CustomerSummary(
            UUID id,
            CustomerKind kind,
            CustomerName name,
            String displayName,
            String phone,
            DocumentType documentType,
            String documentNumber,
            Long creditLimitCents,
            long balanceCents,
            String address,
            UUID customerTypeId,
            String customerTypeName) {}

    public record CustomerDetail(
            UUID id,
            int version,
            CustomerKind kind,
            CustomerName name,
            String displayName,
            String phone,
            DocumentType documentType,
            String documentNumber,
            String note,
            Long creditLimitCents,
            long balanceCents,
            Instant createdAt,
            String address,
            UUID customerTypeId,
            String customerTypeName) {}

    /** When a business asks for a piece of customer data: never, when lending, when invoicing, or always. */
    public enum Requirement {
        NEVER,
        ON_CREDIT,
        ON_INVOICE,
        ALWAYS;

        public boolean asksWhen(Moment moment) {
            return this == ALWAYS || (this == ON_CREDIT && moment == Moment.CREDIT) || (this == ON_INVOICE && moment == Moment.INVOICE);
        }
    }

    /** The moments a customer's data is checked: when saved, when lent to, and when named on an invoice. */
    public enum Moment {
        SAVE,
        CREDIT,
        INVOICE
    }

    /** Each business decides these; the name is always asked, because a customer without one cannot be found again. */
    public record CustomerRequirements(Requirement phone, Requirement document, Requirement address) {

        public static CustomerRequirements none() {
            return new CustomerRequirements(Requirement.NEVER, Requirement.NEVER, Requirement.NEVER);
        }
    }
}
