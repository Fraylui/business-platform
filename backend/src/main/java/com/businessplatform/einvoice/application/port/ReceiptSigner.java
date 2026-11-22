package com.businessplatform.einvoice.application.port;

import java.time.LocalDate;
import org.w3c.dom.Document;

/** Signs a receipt with the business's own certificate. The certificate never leaves the server. */
public interface ReceiptSigner {

    /** The signed bytes exactly as they will be sent, and the digest printed on the receipt and in its QR. */
    record SignedXml(byte[] xml, String digest) {
    }

    /** What a certificate file says about itself, checked before it is kept. */
    record CertificateFacts(String subject, LocalDate validFrom, LocalDate validUntil) {
    }

    SignedXml sign(Document unsigned, byte[] pkcs12, char[] password);

    CertificateFacts inspect(byte[] pkcs12, char[] password);
}
