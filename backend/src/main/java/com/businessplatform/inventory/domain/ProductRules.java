package com.businessplatform.inventory.domain;

import static com.businessplatform.inventory.domain.InventoryModels.ONE_UNIT;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.domain.InventoryModels.PresentationDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductDraft;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.SerialKind;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.InventoryModels.VariantDraft;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Keeps every product coherent, whatever kind of business it belongs to. */
public final class ProductRules {

    private static final String DEFAULT_VARIANT = "Única";
    private static final Pattern BARCODE = Pattern.compile("^[0-9A-Za-z-]{4,32}$");
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private ProductRules() {}

    /** Returns a clean copy of the product, or explains what must be corrected. */
    public static ProductDraft validated(ProductDraft draft) {
        var name = required(draft.name(), "Escribe el nombre del producto.");
        var service = draft.kind() == ProductKind.SERVICE;
        var tracking = service ? Tracking.NONE : draft.tracking();
        var unit = service ? StockUnit.UNIT : draft.unit();
        if (tracking == Tracking.SERIAL && unit != StockUnit.UNIT) {
            throw invalid("Un producto con número de serie se cuenta por unidades.");
        }
        if (draft.minimumStock() < 0) {
            throw invalid("El stock mínimo no puede ser negativo.");
        }
        if (draft.warrantyMonths() != null && (draft.warrantyMonths() < 1 || draft.warrantyMonths() > 240)) {
            throw invalid("La garantía debe estar entre 1 y 240 meses.");
        }
        var axes = cleanAxes(draft.variantAxes());
        var variants = cleanVariants(draft.variants(), axes);
        var presentations = cleanPresentations(draft.presentations());
        if (presentations.isEmpty()) {
            throw invalid("Agrega al menos un precio de venta.");
        }
        if ((service || tracking == Tracking.SERIAL) && presentations.stream().anyMatch(item -> item.factor() != ONE_UNIT)) {
            throw invalid("Este producto solo se vende por unidad.");
        }
        requireDistinctBarcodes(variants, presentations);
        return new ProductDraft(
                draft.kind(),
                name,
                optional(draft.brand()),
                optional(draft.lineName()),
                unit,
                tracking,
                tracking == Tracking.SERIAL ? Objects.requireNonNullElse(draft.serialKind(), SerialKind.GENERIC) : null,
                service ? 0 : draft.minimumStock(),
                draft.warrantyMonths(),
                optional(draft.compatibility()),
                !service && (draft.requiresPrescription() || draft.controlled()),
                !service && draft.controlled(),
                variants,
                presentations,
                axes);
    }

    /** Text used to search and to detect repeated products, without accents or capital letters. */
    public static String searchText(String name, String brand) {
        var joined = brand == null ? name : name + " " + brand;
        var plain = ACCENTS.matcher(Normalizer.normalize(joined, Normalizer.Form.NFD)).replaceAll("");
        return SPACES.matcher(plain.toLowerCase(Locale.ROOT).strip()).replaceAll(" ");
    }

    /** Up to two qualities a product's variants combine, such as Talla and Color, each named once. */
    private static List<String> cleanAxes(List<String> axes) {
        if (axes == null || axes.isEmpty()) {
            return List.of();
        }
        if (axes.size() > 2) {
            throw invalid("Usa hasta dos características, por ejemplo talla y color.");
        }
        var clean = axes.stream().map(axis -> required(axis, "Escribe el nombre de cada característica.")).toList();
        requireDistinctNames(clean.stream(), "Las características se repiten.");
        return clean;
    }

    private static List<VariantDraft> cleanVariants(List<VariantDraft> variants, List<String> axes) {
        if (variants == null || variants.isEmpty()) {
            if (!axes.isEmpty()) {
                throw invalid("Agrega al menos una combinación.");
            }
            return List.of(new VariantDraft(null, DEFAULT_VARIANT, null, null));
        }
        var clean = variants.stream().map(item -> cleanVariant(item, axes)).toList();
        requireDistinctNames(clean.stream().map(VariantDraft::name), axes.isEmpty() ? "Hay variantes repetidas." : "Hay combinaciones repetidas.");
        return clean;
    }

    /** With axes, the name is made from the values, so the sale, the ticket and the reports always say the same. */
    private static VariantDraft cleanVariant(VariantDraft item, List<String> axes) {
        if (axes.isEmpty()) {
            return new VariantDraft(item.id(), required(item.name(), "Escribe el nombre de cada variante."), optional(item.barcode()), null);
        }
        if (item.values() == null || item.values().size() != axes.size()) {
            throw invalid("Cada combinación necesita un valor por característica.");
        }
        var values = item.values().stream().map(value -> required(value, "Completa cada combinación.")).toList();
        if (values.stream().anyMatch(value -> value.length() > 30)) {
            throw invalid("Cada valor puede tener hasta 30 letras.");
        }
        return new VariantDraft(item.id(), String.join(" · ", values), optional(item.barcode()), values);
    }

    private static List<PresentationDraft> cleanPresentations(List<PresentationDraft> presentations) {
        if (presentations == null) {
            return List.of();
        }
        var clean = presentations.stream().map(ProductRules::cleanPresentation).toList();
        requireDistinctNames(clean.stream().map(PresentationDraft::name), "Hay presentaciones repetidas.");
        return clean;
    }

    private static PresentationDraft cleanPresentation(PresentationDraft item) {
        if (item.factor() <= 0) {
            throw invalid("Cada presentación debe contener una cantidad mayor que cero.");
        }
        if (item.priceCents() < 0) {
            throw invalid("El precio no puede ser negativo.");
        }
        return new PresentationDraft(
                item.id(), required(item.name(), "Escribe el nombre de cada presentación."), item.factor(), item.priceCents(), optional(item.barcode()));
    }

    private static void requireDistinctNames(Stream<String> names, String message) {
        var seen = new HashSet<String>();
        names.map(name -> name.toLowerCase(Locale.ROOT)).forEach(name -> {
            if (!seen.add(name)) {
                throw invalid(message);
            }
        });
    }

    private static void requireDistinctBarcodes(List<VariantDraft> variants, List<PresentationDraft> presentations) {
        var seen = new HashSet<String>();
        Stream.concat(variants.stream().map(VariantDraft::barcode), presentations.stream().map(PresentationDraft::barcode))
                .filter(Objects::nonNull)
                .forEach(code -> {
                    if (!BARCODE.matcher(code).matches()) {
                        throw invalid("Revisa el código de barras: usa de 4 a 32 letras o números.");
                    }
                    if (!seen.add(code)) {
                        throw invalid("El mismo código de barras aparece dos veces.");
                    }
                });
    }

    private static String required(String text, String message) {
        var clean = optional(text);
        if (clean == null) {
            throw invalid(message);
        }
        return clean;
    }

    private static String optional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_PRODUCT", message);
    }
}
