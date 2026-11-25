package com.businessplatform.customer.domain;

import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.PartyFields.DocumentKind;
import com.businessplatform.common.PartyFields;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerName;
import com.businessplatform.customer.domain.CustomerModels.CustomerRequirements;
import com.businessplatform.customer.domain.CustomerModels.Moment;
import java.util.ArrayList;
import java.util.List;

/** Cleans what was typed at the counter and rejects what cannot identify a person or business in Peru. */
public final class CustomerRules {

    private static final int FIRST_NAMES_MAX = 60;
    private static final int SURNAME_MAX = 40;
    private static final int LEGAL_NAME_MAX = 120;
    private static final int TRADE_NAME_MAX = 80;
    private static final int NOTE_MAX = 200;
    private static final long LIMIT_MAX = 100_000_000L;

    private CustomerRules() {}

    static final int ADDRESS_MAX = 200;

    public static CustomerDraft validated(CustomerDraft draft) {
        var kind = draft.kind() == null ? CustomerKind.PERSON : draft.kind();
        var name = cleanName(kind, draft.name() == null ? CustomerName.person(null, null, null) : draft.name());
        var phone = PartyFields.phone(draft.phone());
        var type = draft.documentType() == null ? null : DocumentKind.valueOf(draft.documentType().name());
        var number = PartyFields.documentNumber(type, draft.documentNumber());
        var note = PartyFields.note(draft.note(), NOTE_MAX);
        var limit = draft.creditLimitCents();
        if (limit != null && (limit < 0 || limit > LIMIT_MAX)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_CREDIT_LIMIT", "Revisa el límite de fiado.");
        }
        var address = PartyFields.note(draft.address(), ADDRESS_MAX);
        return new CustomerDraft(kind, name, phone, number == null ? null : draft.documentType(), number, note, limit, address, draft.customerTypeId());
    }

    private static CustomerName cleanName(CustomerKind kind, CustomerName name) {
        if (kind == CustomerKind.COMPANY) {
            return CustomerName.company(
                    PartyFields.requiredName(name.legalName(), LEGAL_NAME_MAX, "Escribe la razón social, hasta %d letras.".formatted(LEGAL_NAME_MAX)),
                    PartyFields.optionalName(name.tradeName(), TRADE_NAME_MAX, "El nombre comercial"));
        }
        return CustomerName.person(
                PartyFields.requiredName(name.firstNames(), FIRST_NAMES_MAX, "Escribe los nombres del cliente, hasta %d letras.".formatted(FIRST_NAMES_MAX)),
                PartyFields.optionalName(name.paternalSurname(), SURNAME_MAX, "El apellido paterno"),
                PartyFields.optionalName(name.maternalSurname(), SURNAME_MAX, "El apellido materno"));
    }

    /** What this business asks for at this moment and the customer does not have, in words for the counter. */
    public static List<String> missing(CustomerRequirements requirements, Moment moment, String phone, String documentNumber, String address) {
        var missing = new ArrayList<String>();
        if (requirements.phone().asksWhen(moment) && phone == null) {
            missing.add("el celular");
        }
        if (requirements.document().asksWhen(moment) && documentNumber == null) {
            missing.add("el DNI o RUC");
        }
        if (requirements.address().asksWhen(moment) && address == null) {
            missing.add("la dirección");
        }
        return missing;
    }

    public static void requireComplete(CustomerRequirements requirements, Moment moment, String phone, String documentNumber, String address) {
        var missing = missing(requirements, moment, phone, documentNumber, address);
        if (!missing.isEmpty()) {
            var when = switch (moment) {
                case SAVE -> "Tu negocio pide";
                case CREDIT -> "Para fiar, tu negocio pide";
                case INVOICE -> "Para facturar, tu negocio pide";
            };
            throw new DomainException(Kind.UNPROCESSABLE, "CUSTOMER_DATA_REQUIRED",
                    "%s %s del cliente. Complétalo en su ficha.".formatted(when, String.join(", ", missing)));
        }
    }
}
