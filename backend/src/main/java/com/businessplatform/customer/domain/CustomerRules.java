package com.businessplatform.customer.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.customer.domain.CustomerModels.CustomerDraft;
import com.businessplatform.customer.domain.CustomerModels.CustomerKind;
import com.businessplatform.customer.domain.CustomerModels.CustomerName;
import com.businessplatform.customer.domain.CustomerModels.DocumentType;
import java.util.Locale;
import java.util.regex.Pattern;

/** Cleans what was typed at the counter and rejects what cannot identify a person or business in Peru. */
public final class CustomerRules {

    private static final int FIRST_NAMES_MAX = 60;
    private static final int SURNAME_MAX = 40;
    private static final int LEGAL_NAME_MAX = 120;
    private static final int TRADE_NAME_MAX = 80;
    private static final int NOTE_MAX = 200;
    private static final long LIMIT_MAX = 100_000_000L;
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern PHONE = Pattern.compile("^9\\d{8}$");
    private static final Pattern DNI = Pattern.compile("^\\d{8}$");
    private static final Pattern RUC = Pattern.compile("^(10|15|17|20)\\d{9}$");
    private static final Pattern CE = Pattern.compile("^[A-Z0-9]{8,12}$");

    private CustomerRules() {}

    public static CustomerDraft validated(CustomerDraft draft) {
        var kind = draft.kind() == null ? CustomerKind.PERSON : draft.kind();
        var name = cleanName(kind, draft.name() == null ? CustomerName.person(null, null, null) : draft.name());
        var phone = compact(draft.phone());
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_PHONE", "El celular debe tener 9 números y empezar con 9.");
        }
        var number = compact(draft.documentNumber());
        number = number == null ? null : number.toUpperCase(Locale.ROOT);
        var type = number == null ? null : draft.documentType();
        if (number != null && !validDocument(type, number)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_DOCUMENT", "Revisa el tipo y el número de documento.");
        }
        var note = text(draft.note());
        if (note != null && note.length() > NOTE_MAX) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_NOTE", "La nota puede tener hasta %d letras.".formatted(NOTE_MAX));
        }
        var limit = draft.creditLimitCents();
        if (limit != null && (limit < 0 || limit > LIMIT_MAX)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_CREDIT_LIMIT", "Revisa el límite de fiado.");
        }
        return new CustomerDraft(kind, name, phone, type, number, note, limit);
    }

    private static CustomerName cleanName(CustomerKind kind, CustomerName name) {
        if (kind == CustomerKind.COMPANY) {
            var legal = text(name.legalName());
            if (legal == null || legal.length() > LEGAL_NAME_MAX) {
                throw invalidName("Escribe la razón social, hasta %d letras.".formatted(LEGAL_NAME_MAX));
            }
            return CustomerName.company(legal, limited(text(name.tradeName()), TRADE_NAME_MAX, "El nombre comercial"));
        }
        var first = text(name.firstNames());
        if (first == null || first.length() > FIRST_NAMES_MAX) {
            throw invalidName("Escribe los nombres del cliente, hasta %d letras.".formatted(FIRST_NAMES_MAX));
        }
        return CustomerName.person(
                first, limited(text(name.paternalSurname()), SURNAME_MAX, "El apellido paterno"),
                limited(text(name.maternalSurname()), SURNAME_MAX, "El apellido materno"));
    }

    private static String limited(String value, int max, String label) {
        if (value != null && value.length() > max) {
            throw invalidName("%s puede tener hasta %d letras.".formatted(label, max));
        }
        return value;
    }

    private static DomainException invalidName(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_NAME", message);
    }

    private static boolean validDocument(DocumentType type, String number) {
        if (type == null) {
            return false;
        }
        return switch (type) {
            case DNI -> DNI.matcher(number).matches();
            case RUC -> RUC.matcher(number).matches();
            case CE -> CE.matcher(number).matches();
        };
    }

    private static String text(String value) {
        if (value == null) {
            return null;
        }
        var clean = SPACES.matcher(value.strip()).replaceAll(" ");
        return clean.isEmpty() ? null : clean;
    }

    private static String compact(String value) {
        if (value == null) {
            return null;
        }
        var clean = SPACES.matcher(value).replaceAll("");
        return clean.isEmpty() ? null : clean;
    }
}
