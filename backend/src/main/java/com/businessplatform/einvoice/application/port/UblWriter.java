package com.businessplatform.einvoice.application.port;

import com.businessplatform.einvoice.domain.DailySummary;
import com.businessplatform.einvoice.domain.ReceiptDocument;
import org.w3c.dom.Document;

/** Turns a receipt or a daily summary into the XML the tax office reads, still unsigned. */
public interface UblWriter {

    Document write(ReceiptDocument receipt);

    Document write(DailySummary summary);
}
