package com.businessplatform.purchase.domain;

import com.businessplatform.common.PartyFields.DocumentKind;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/** The vocabulary of suppliers. Each part of a name is kept apart, and money is in cents. */
public final class SupplierModels {

    private SupplierModels() {}

    public enum SupplierKind {
        PERSON,
        COMPANY
    }

    /** A person needs only first names; a company needs only its legal name. */
    public record SupplierName(String firstNames, String paternalSurname, String maternalSurname, String legalName, String tradeName) {

        public static SupplierName person(String firstNames, String paternalSurname, String maternalSurname) {
            return new SupplierName(firstNames, paternalSurname, maternalSurname, null, null);
        }

        public static SupplierName company(String legalName, String tradeName) {
            return new SupplierName(null, null, null, legalName, tradeName);
        }

        /** Built only to show it, never stored. */
        public String display() {
            if (legalName != null) {
                return tradeName == null ? legalName : tradeName + " (" + legalName + ")";
            }
            return String.join(" ", Stream.of(firstNames, paternalSurname, maternalSurname).filter(Objects::nonNull).toList());
        }
    }

    /** {@code creditDays} is how long this supplier usually gives to pay. */
    public record SupplierDraft(
            SupplierKind kind, SupplierName name, String phone, DocumentKind documentType, String documentNumber, Integer creditDays, String note) {}

    public record SupplierSummary(
            UUID id,
            SupplierKind kind,
            SupplierName name,
            String displayName,
            String phone,
            DocumentKind documentType,
            String documentNumber,
            Integer creditDays,
            long owedCents) {}

    public record SupplierDetail(
            UUID id,
            int version,
            SupplierKind kind,
            SupplierName name,
            String displayName,
            String phone,
            DocumentKind documentType,
            String documentNumber,
            Integer creditDays,
            String note,
            long owedCents,
            Instant createdAt) {}
}
