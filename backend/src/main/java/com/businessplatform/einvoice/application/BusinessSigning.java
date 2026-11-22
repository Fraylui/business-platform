package com.businessplatform.einvoice.application;

import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.einvoice.application.port.ReceiptSigner;
import com.businessplatform.einvoice.application.port.ReceiptSigner.SignedXml;
import com.businessplatform.tenancy.SecretSealer;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

/** Opens the business's sealed certificate only for the moment of signing, and wipes the password right after. */
@Component
public class BusinessSigning {

    private final EInvoiceStore store;
    private final ReceiptSigner signer;
    private final SecretSealer sealer;

    BusinessSigning(EInvoiceStore store, ReceiptSigner signer, SecretSealer sealer) {
        this.store = store;
        this.signer = signer;
        this.sealer = sealer;
    }

    public SignedXml sign(UUID businessId, Document unsigned) {
        var credential = store.credential(businessId);
        if (!credential.hasCertificate()) {
            throw new IllegalStateException("The business has no certificate to sign with");
        }
        var password = sealer.open(credential.certificatePasswordSealed(), EInvoiceSetupUseCases.certificatePasswordContext(businessId)).toCharArray();
        try {
            var certificate = Base64.getDecoder().decode(sealer.open(credential.certificateSealed(), EInvoiceSetupUseCases.certificateContext(businessId)));
            return signer.sign(unsigned, certificate, password);
        } finally {
            Arrays.fill(password, (char) 0);
        }
    }
}
