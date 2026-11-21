/** A quality the variants combine, such as Talla or Color, with the values the business carries. */
export interface Axis {
  name: string;
  values: string[];
}

/** One combination of values, keeping the id and the barcode of the variant it already was. */
export interface Combination {
  key: string;
  id?: string;
  values: string[];
  name: string;
  barcode: string;
}

export const MAX_AXES = 2;
export const MAX_VALUE = 30;
/** More than this is a typing mistake, not a shop: a tall grid of 12 sizes by 12 colors is already 144. */
export const MAX_COMBINATIONS = 200;

/** Ready-made size runs, so a boutique taps once instead of typing every size. */
export const SIZE_RUNS: { label: string; values: string[] }[] = [
  { label: "XS a XL", values: ["XS", "S", "M", "L", "XL"] },
  { label: "S a XXL", values: ["S", "M", "L", "XL", "XXL"] },
  {
    label: "Calzado 35 a 42",
    values: ["35", "36", "37", "38", "39", "40", "41", "42"],
  },
  {
    label: "Niños 2 a 16",
    values: ["2", "4", "6", "8", "10", "12", "14", "16"],
  },
  { label: "Jean 26 a 36", values: ["26", "28", "30", "32", "34", "36"] },
];

export const COMMON_COLORS = ["Negro", "Blanco", "Azul", "Rojo", "Gris", "Beige", "Verde", "Rosado"];

const keyOf = (values: string[]) => values.map((value) => value.toLocaleLowerCase("es-PE")).join("\u0000");

/** The name every screen shows for a combination: "M · Negro". */
export function combinationName(values: string[]): string {
  return values.join(" · ");
}

/**
 * Splits what a person typed into clean values: commas, semicolons or line breaks separate them, extra spaces go,
 * and a value already in the list (in any case) is not added twice.
 */
export function addValues(current: string[], typed: string): string[] {
  const next = [...current];
  for (const raw of typed.split(/[,;\n]/)) {
    const value = raw.replace(/\s+/g, " ").trim().slice(0, MAX_VALUE);
    if (value && !next.some((item) => item.toLocaleLowerCase("es-PE") === value.toLocaleLowerCase("es-PE"))) next.push(value);
  }
  return next;
}

/** Every combination of the axes' values, in reading order; axes without values are left out. */
export function combinations(axes: Axis[]): string[][] {
  const used = axes.filter((axis) => axis.name.trim() && axis.values.length > 0);
  if (used.length === 0) return [];
  return used.reduce<string[][]>((rows, axis) => rows.flatMap((row) => axis.values.map((value) => [...row, value])), [[]]);
}

/**
 * The combinations to save. A combination that already existed keeps its id and barcode, so its stock and history
 * stay with it; the ones the person switched off are left out.
 */
export function buildCombinations(axes: Axis[], existing: Combination[], off: Set<string>): Combination[] {
  const known = new Map(existing.map((item) => [keyOf(item.values), item]));
  return combinations(axes)
    .filter((values) => !off.has(keyOf(values)))
    .map((values) => {
      const before = known.get(keyOf(values));
      return {
        key: keyOf(values),
        id: before?.id,
        values,
        name: combinationName(values),
        barcode: before?.barcode ?? "",
      };
    });
}

export { keyOf as combinationKey };

/** The axes a saved product was built with, read back from its variants. */
export function axesFrom(names: string[], variants: { values?: string[] | null }[]): Axis[] {
  return names.map((name, position) => ({
    name,
    values: variants.reduce<string[]>((values, variant) => {
      const value = variant.values?.[position];
      return value && !values.includes(value) ? [...values, value] : values;
    }, []),
  }));
}

interface Choosable {
  id: string;
  values?: string[] | null;
  available: number;
}

/** The variant that matches one pick per characteristic, once every characteristic is picked. */
export function pickVariant<T extends Choosable>(variants: T[], picks: (string | null)[]): T | undefined {
  if (picks.some((pick) => pick === null)) return undefined;
  return variants.find((variant) => picks.every((pick, axis) => variant.values?.[axis] === pick));
}

/**
 * Whether a value can still be chosen given the other picks, and how many are left: an "L" in red that was never
 * bought does not show as a choice, and one that sold out shows as such.
 */
export function valueChoice(variants: Choosable[], picks: (string | null)[], axis: number, value: string): { exists: boolean; available: number } {
  const matching = variants.filter((variant) => variant.values?.[axis] === value && picks.every((pick, other) => other === axis || pick === null || variant.values?.[other] === pick));
  return { exists: matching.length > 0, available: matching.reduce((sum, variant) => sum + Math.max(0, variant.available), 0) };
}
