import { formatStock, type StockUnit } from "@/domain/inventory";
import { axesFrom, combinationKey } from "@/domain/variants";
import type { ProductDetail } from "@/lib/api";

/**
 * Stock by size and color at a glance: rows are the first characteristic, columns the second, with totals on both
 * edges. Empty cells stand out, so the owner sees which sizes to reorder.
 */
export function StockGrid({ product }: { product: ProductDetail }) {
  const unit = product.unit as StockUnit;
  const axes = axesFrom(product.variantAxes, product.variants);
  const stock = new Map(product.variants.map((variant) => [combinationKey(variant.values ?? []), variant.stock]));
  const total = product.variants.reduce((sum, variant) => sum + variant.stock, 0);
  const empty = product.variants.filter((variant) => variant.stock <= 0).length;
  const low = (value: number) => value > 0 && product.minimumStock > 0 && value <= product.minimumStock;
  const cellTone = (value: number | undefined) =>
    value === undefined ? "text-ink-faint" : value <= 0 ? "bg-danger/10 font-semibold text-danger" : low(value) ? "bg-warn-wash font-semibold text-warn" : "font-semibold";

  const summary = (
    <p className="text-[13px] text-ink-soft">
      {formatStock(total, unit)} en total
      {empty > 0 && <span className="text-danger"> · {empty === 1 ? "1 combinación agotada" : `${empty} combinaciones agotadas`}</span>}
    </p>
  );

  if (axes.length === 2) {
    const [rows, columns] = axes;
    const at = (row: string, column: string) => stock.get(combinationKey([row, column]));
    const sum = (values: (number | undefined)[]) => values.reduce<number>((acc, value) => acc + (value ?? 0), 0);
    return (
      <section aria-label="Stock por talla y color" className="space-y-2">
        <h3 className="text-sm font-semibold text-ink-soft">
          Stock por {rows.name.toLocaleLowerCase("es-PE")} y {columns.name.toLocaleLowerCase("es-PE")}
        </h3>
        <div className="overflow-x-auto rounded-xl border border-rule">
          <table className="w-full min-w-max border-collapse text-center text-sm tabular">
            <caption className="sr-only">
              Stock por {rows.name} y {columns.name}
            </caption>
            <thead>
              <tr className="bg-shelf text-xs">
                <th scope="col" className="sticky left-0 bg-shelf px-3 py-2 text-left font-medium text-ink-soft">
                  {rows.name}
                </th>
                {columns.values.map((column) => (
                  <th key={column} scope="col" className="px-3 py-2 font-semibold">
                    {column}
                  </th>
                ))}
                <th scope="col" className="border-l border-rule px-3 py-2 font-medium text-ink-soft">
                  Total
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.values.map((row) => (
                <tr key={row} className="border-t border-rule-soft">
                  <th scope="row" className="sticky left-0 bg-counter px-3 py-2 text-left font-semibold">
                    {row}
                  </th>
                  {columns.values.map((column) => {
                    const value = at(row, column);
                    return (
                      <td key={column} className="p-1">
                        <span className={`block rounded-md px-2 py-1.5 ${cellTone(value)}`} title={value === undefined ? "No se vende" : undefined}>
                          {value === undefined ? "·" : formatStock(value, unit)}
                        </span>
                      </td>
                    );
                  })}
                  <td className="border-l border-rule px-3 py-2 font-mono text-ink-mid">{formatStock(sum(columns.values.map((column) => at(row, column))), unit)}</td>
                </tr>
              ))}
              <tr className="border-t border-rule bg-shelf text-ink-mid">
                <th scope="row" className="sticky left-0 bg-shelf px-3 py-2 text-left text-xs font-medium">
                  Total
                </th>
                {columns.values.map((column) => (
                  <td key={column} className="px-3 py-2 font-mono">
                    {formatStock(sum(rows.values.map((row) => at(row, column))), unit)}
                  </td>
                ))}
                <td className="border-l border-rule px-3 py-2 font-mono font-semibold text-ink">{formatStock(total, unit)}</td>
              </tr>
            </tbody>
          </table>
        </div>
        {summary}
      </section>
    );
  }

  return (
    <section aria-label={axes.length === 1 ? `Stock por ${axes[0].name}` : "Variantes"} className="space-y-2">
      <h3 className="text-sm font-semibold text-ink-soft">{axes.length === 1 ? `Stock por ${axes[0].name.toLocaleLowerCase("es-PE")}` : "Variantes"}</h3>
      <ul className="flex flex-wrap gap-2">
        {product.variants.map((variant) => (
          <li key={variant.id} className={`flex min-w-16 flex-col items-center rounded-lg border border-rule px-3 py-1.5 ${cellTone(variant.stock)}`}>
            <span className="text-sm font-semibold">{variant.name}</span>
            <span className="font-mono text-xs tabular">{formatStock(variant.stock, unit)}</span>
          </li>
        ))}
      </ul>
      {summary}
    </section>
  );
}
