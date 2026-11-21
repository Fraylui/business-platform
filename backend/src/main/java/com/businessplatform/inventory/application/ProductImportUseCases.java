package com.businessplatform.inventory.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.ProductStore;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.StockAction;
import com.businessplatform.inventory.domain.InventoryModels.StockRequest;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.ProductImport;
import com.businessplatform.inventory.domain.ProductImport.Row;
import com.businessplatform.inventory.domain.ProductRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Loads a business's products from the sheet it filled in Excel. The preview says what each row will do; the import saves
 * every new product and its opening stock in one transaction, so a file goes in whole or not at all.
 */
@Service
public class ProductImportUseCases {

    private static final long ONE = 1_000;

    public enum RowStatus {
        NEW,
        DUPLICATE,
        ERROR
    }

    public record ImportRow(int line, String name, String brand, StockUnit unit, Long priceCents, long openingStock, RowStatus status, String message) {}

    public record ImportPreview(List<ImportRow> rows, int newCount, int duplicateCount, int errorCount) {}

    public record ImportResult(int created, int skipped) {}

    private record Checked(ImportPreview preview, List<Row> toCreate) {}

    private final ProductStore store;
    private final ProductUseCases products;
    private final StockUseCases stock;

    public ProductImportUseCases(ProductStore store, ProductUseCases products, StockUseCases stock) {
        this.store = store;
        this.products = products;
        this.stock = stock;
    }

    /** {@code branchId} is where the opening stock would go; without it, stock is not checked against the role. */
    public ImportPreview preview(AccessContext context, UUID branchId, String content) {
        return check(context.businessId(), content, branchId == null || canStock(context, branchId)).preview();
    }

    private static boolean canStock(AccessContext context, UUID branchId) {
        return context.allows(Permission.STOCK_ADJUST, branchId, context.personId());
    }

    public ImportResult importProducts(AccessContext context, UUID branchId, String content) {
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var checked = check(businessId, content, canStock(context, branchId));
            if (checked.preview().errorCount() > 0) {
                throw new DomainException(Kind.UNPROCESSABLE, "IMPORT_HAS_ERRORS", "Corrige las filas con error antes de importar.");
            }
            if (checked.toCreate().isEmpty()) {
                throw new DomainException(Kind.UNPROCESSABLE, "NOTHING_TO_IMPORT", "No hay productos nuevos en el archivo.");
            }
            for (var row : checked.toCreate()) {
                var productId = products.create(context, draftOf(row));
                if (row.openingStock() > 0) {
                    var cost = row.unitCostCents() == null ? null : Math.round((double) row.unitCostCents() * row.openingStock() / ONE);
                    try {
                        stock.record(context, new StockRequest(
                                productId, null, branchId, StockAction.OPENING, row.openingStock(), cost, null, null, null, "Importado desde Excel"));
                    } catch (DomainException problem) {
                        // Say which row stopped the import, so the owner knows what to fix in the sheet.
                        throw new DomainException(problem.kind(), problem.code(), "Fila %d (%s): %s".formatted(row.line(), row.name(), problem.getMessage()));
                    }
                }
            }
            return new ImportResult(checked.toCreate().size(), checked.preview().duplicateCount());
        });
    }

    private Checked check(UUID businessId, String content, boolean stockAllowed) {
        var parsed = ProductImport.parse(content);
        var rows = new ArrayList<ImportRow>();
        var toCreate = new ArrayList<Row>();
        parsed.problems().forEach(problem -> rows.add(new ImportRow(problem.line(), null, null, null, null, 0, RowStatus.ERROR, problem.message())));

        var texts = parsed.rows().stream().map(row -> ProductRules.searchText(row.name(), row.brand())).toList();
        var codes = parsed.rows().stream().map(Row::barcode).filter(Objects::nonNull).toList();
        var existingNames = store.activeSearchTexts(businessId, texts);
        var takenCodes = store.takenBarcodes(businessId, codes);
        var namesInFile = new HashMap<String, Integer>();
        var codesInFile = new HashMap<String, Integer>();

        for (var row : parsed.rows()) {
            var text = ProductRules.searchText(row.name(), row.brand());
            String error = null;
            try {
                ProductRules.validated(draftOf(row));
            } catch (DomainException problem) {
                error = problem.getMessage();
            }
            if (error == null && row.openingStock() > 0 && !stockAllowed) {
                error = "Tu rol no puede registrar stock: deja vacío el Stock inicial de esta fila.";
            }
            String duplicate = null;
            if (error == null) {
                if (namesInFile.containsKey(text)) {
                    duplicate = "Repetido: ya está en la fila %d.".formatted(namesInFile.get(text));
                } else if (existingNames.contains(text)) {
                    duplicate = "Ya está en tus productos.";
                } else if (row.barcode() != null && codesInFile.containsKey(row.barcode())) {
                    error = "El código de barras ya está en la fila %d.".formatted(codesInFile.get(row.barcode()));
                } else if (row.barcode() != null && takenCodes.contains(row.barcode())) {
                    error = "El código de barras %s ya es de otro producto.".formatted(row.barcode());
                }
            }
            if (error == null) {
                namesInFile.putIfAbsent(text, row.line());
                if (row.barcode() != null) {
                    codesInFile.putIfAbsent(row.barcode(), row.line());
                }
            }
            var status = error != null ? RowStatus.ERROR : duplicate != null ? RowStatus.DUPLICATE : RowStatus.NEW;
            rows.add(new ImportRow(row.line(), row.name(), row.brand(), row.unit(), row.priceCents(), row.openingStock(), status, error != null ? error : duplicate));
            if (status == RowStatus.NEW) {
                toCreate.add(row);
            }
        }
        rows.sort(Comparator.comparingInt(ImportRow::line));
        var preview = new ImportPreview(
                List.copyOf(rows),
                count(rows, RowStatus.NEW),
                count(rows, RowStatus.DUPLICATE),
                count(rows, RowStatus.ERROR));
        return new Checked(preview, List.copyOf(toCreate));
    }

    private static int count(List<ImportRow> rows, RowStatus status) {
        return (int) rows.stream().filter(row -> row.status() == status).count();
    }

    private static ProductDraft draftOf(Row row) {
        return new ProductDraft(
                ProductKind.PRODUCT, row.name(), row.brand(), row.lineName(), row.unit(), Tracking.NONE, null, row.minimumStock(), null, null, false,
                false, List.of(), List.of(new PresentationDraft(null, presentationName(row.unit()), ONE, row.priceCents(), row.barcode())), List.of());
    }

    /** The single way each product is sold when it comes from the sheet: one unit, one kilo, one liter or one meter. */
    private static String presentationName(StockUnit unit) {
        return switch (unit) {
            case UNIT -> "Unidad";
            case KILOGRAM -> "Kilo";
            case LITER -> "Litro";
            case METER -> "Metro";
        };
    }
}
