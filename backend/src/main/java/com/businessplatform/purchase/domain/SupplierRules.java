package com.businessplatform.purchase.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.common.PartyFields;
import com.businessplatform.purchase.domain.SupplierModels.SupplierDraft;
import com.businessplatform.purchase.domain.SupplierModels.SupplierKind;
import com.businessplatform.purchase.domain.SupplierModels.SupplierName;

/** Cleans a supplier the same way as a customer, so both identify people and businesses alike. */
public final class SupplierRules {

    private static final int FIRST_NAMES_MAX = 60;
    private static final int SURNAME_MAX = 40;
    private static final int LEGAL_NAME_MAX = 120;
    private static final int TRADE_NAME_MAX = 80;
    private static final int NOTE_MAX = 200;
    private static final int CREDIT_DAYS_MAX = 365;

    private SupplierRules() {}

    public static SupplierDraft validated(SupplierDraft draft) {
        var kind = draft.kind() == null ? SupplierKind.PERSON : draft.kind();
        var name = draft.name() == null ? SupplierName.person(null, null, null) : draft.name();
        var clean = kind == SupplierKind.COMPANY
                ? SupplierName.company(
                        PartyFields.requiredName(name.legalName(), LEGAL_NAME_MAX, "Escribe la razón social, hasta %d letras.".formatted(LEGAL_NAME_MAX)),
                        PartyFields.optionalName(name.tradeName(), TRADE_NAME_MAX, "El nombre comercial"))
                : SupplierName.person(
                        PartyFields.requiredName(name.firstNames(), FIRST_NAMES_MAX, "Escribe los nombres del proveedor, hasta %d letras.".formatted(FIRST_NAMES_MAX)),
                        PartyFields.optionalName(name.paternalSurname(), SURNAME_MAX, "El apellido paterno"),
                        PartyFields.optionalName(name.maternalSurname(), SURNAME_MAX, "El apellido materno"));
        var number = PartyFields.documentNumber(draft.documentType(), draft.documentNumber());
        var days = draft.creditDays();
        if (days != null && (days < 0 || days > CREDIT_DAYS_MAX)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_CREDIT_DAYS", "Los días de crédito van de 0 a %d.".formatted(CREDIT_DAYS_MAX));
        }
        return new SupplierDraft(
                kind, clean, PartyFields.phone(draft.phone()), number == null ? null : draft.documentType(), number, days, PartyFields.note(draft.note(), NOTE_MAX));
    }
}
