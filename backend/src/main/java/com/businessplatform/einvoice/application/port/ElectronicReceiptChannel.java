package com.businessplatform.einvoice.application.port;

import java.util.List;

/**
 * The road to the tax office. The only implementation today talks to SUNAT directly; an OSE would be another one,
 * with nothing else changing.
 */
public interface ElectronicReceiptChannel {

    /** Who sends: the business RUC and its secondary SOL user, in the test or the production environment. */
    record Access(boolean production, String ruc, String solUser, String solPassword) {

        @Override
        public String toString() {
            return "Access[production=" + production + ", ruc=" + ruc + "]";
        }
    }

    /**
     * What came back. {@code code} is the tax office's number (0 accepted, 98 still processing a summary), a fault
     * number, or {@code null} when nothing arrived at all (timeout, network down): then nobody knows what happened.
     */
    record Answer(String code, String description, List<String> notes, byte[] cdr, String ticket) {

        public static Answer nothing(String why) {
            return new Answer(null, why, List.of(), null, null);
        }
    }

    /** Invoices and credit notes: answered at once with the constancy of reception (CDR). */
    Answer sendBill(Access access, String fileName, byte[] signedXml);

    /** Daily summaries and voiding notices: answered with a ticket to ask about later. */
    Answer sendSummary(Access access, String fileName, byte[] signedXml);

    Answer status(Access access, String ticket);
}
