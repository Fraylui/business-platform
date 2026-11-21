package com.businessplatform.report.application.port;

import java.util.List;
import java.util.UUID;

/** Everything a business has recorded, one table at a time, already written the way a person reads it. */
public interface ExportStore {

    /** Each kind of record the business can take with it. */
    enum Sheet {
        PRODUCTS("productos"),
        STOCK("stock"),
        SALES("ventas"),
        SALE_LINES("ventas-detalle"),
        SALE_PAYMENTS("ventas-pagos"),
        CUSTOMERS("clientes"),
        SUPPLIERS("proveedores"),
        PURCHASES("compras"),
        PURCHASE_LINES("compras-detalle"),
        STOCK_MOVEMENTS("movimientos-de-stock");

        private final String fileName;

        Sheet(String fileName) {
            this.fileName = fileName;
        }

        public String fileName() {
            return fileName + ".csv";
        }
    }

    record Table(List<String> header, List<List<String>> rows) {}

    Table table(UUID businessId, Sheet sheet);
}
