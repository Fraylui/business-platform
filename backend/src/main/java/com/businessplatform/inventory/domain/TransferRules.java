package com.businessplatform.inventory.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.domain.TransferModels.TransferStatus;
import java.util.List;
import java.util.UUID;

/** What a transfer may carry and how it ends. What arrives is never more than what was sent. */
public final class TransferRules {

    public static final int MAX_LINES = 200;
    public static final int MAX_NOTE = 200;
    public static final int MAX_REASON = 120;

    private TransferRules() {}

    public static String code(long number) {
        return "T-%06d".formatted(number);
    }

    public static void validateRoute(UUID fromBranchId, UUID toBranchId) {
        if (fromBranchId.equals(toBranchId)) {
            throw unprocessable("TRANSFER_SAME_BRANCH", "Elige otra sucursal de destino.");
        }
    }

    /** Less than sent needs a short reason, such as "Se rompió". */
    public static void validateReceived(long sent, long received, String reason) {
        if (received < 0 || received > sent) {
            throw unprocessable("RECEIVED_TOO_MUCH", "No se puede recibir más de lo que se envió.");
        }
        var cleaned = reason == null ? "" : reason.strip();
        if (received < sent && (cleaned.isEmpty() || cleaned.length() > MAX_REASON)) {
            throw unprocessable("REASON_REQUIRED", "Di en pocas palabras por qué llegó menos (hasta %d letras).".formatted(MAX_REASON));
        }
    }

    /** Each pair is what was sent and what arrived of one line. */
    public static TransferStatus statusAfter(List<long[]> sentAndReceived) {
        return sentAndReceived.stream().anyMatch(pair -> pair[1] < pair[0]) ? TransferStatus.RECEIVED_SHORT : TransferStatus.RECEIVED;
    }

    private static DomainException unprocessable(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
