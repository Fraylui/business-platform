package com.businessplatform.report.application.port;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Everything a business has recorded, one table at a time, already written the way a person reads it. */
public interface ExportStore {

    /** Each kind of record the business can take with it. */
    enum Sheet {
        PRODUCTS("productos"),
        STOCK("stock"),
        SALES("ventas"),
        SALE_LINES("ventas-detalle"),
        SALE_PAYMENTS("ventas-pagos"),
        SALE_RETURNS("devoluciones"),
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

    /** Receives a sheet's column names first, then each row as it is read, so no sheet is ever held whole in memory. */
    interface Rows {
        void header(List<String> names);

        void row(List<String> values);
    }

    /** Runs the reads as one consistent picture of the business, so the sheets agree with each other. */
    <T> T inOnePicture(UUID businessId, Supplier<T> reads);

    void read(UUID businessId, Sheet sheet, Rows rows);
}
