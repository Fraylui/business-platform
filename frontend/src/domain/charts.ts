/** Clean axis steps from zero: 1, 2, 2.5 or 5 times a power of ten, so ticks read as round numbers. */
export function niceTicks(max: number, count = 4): number[] {
  if (!(max > 0)) return [0];
  const rough = max / count;
  const power = 10 ** Math.floor(Math.log10(rough));
  const step = [1, 2, 2.5, 5, 10].map((factor) => factor * power).find((candidate) => candidate >= rough) ?? 10 * power;
  const top = Math.ceil(max / step) * step;
  const ticks: number[] = [];
  for (let value = 0; value <= top + step / 2; value += step) ticks.push(Math.round(value * 1000) / 1000);
  return ticks;
}

/** Money for an axis: whole soles under a thousand, then "mil" with at most one decimal. */
export function compactMoney(cents: number): string {
  const soles = cents / 100;
  if (Math.abs(soles) < 1000) return `S/ ${Math.round(soles)}`;
  const thousands = soles / 1000;
  const text = Math.abs(thousands) >= 100 ? String(Math.round(thousands)) : String(Math.round(thousands * 10) / 10);
  return `S/ ${text} mil`;
}

/** Evenly spaced positions for labels that would collide: keeps the first, the last and every n-th in between. */
export function labelEvery(count: number, room: number, labelWidth: number): number {
  if (count <= 1) return 1;
  const fits = Math.max(1, Math.floor(room / labelWidth));
  return Math.max(1, Math.ceil(count / fits));
}

/** The index nearest to a horizontal position, for a crosshair that snaps to data. */
export function nearestIndex(x: number, count: number, width: number): number {
  if (count <= 1 || width <= 0) return 0;
  const step = width / (count - 1);
  return Math.min(count - 1, Math.max(0, Math.round(x / step)));
}

/**
 * A smooth path through the points that never overshoots them (monotone cubic, Fritsch–Carlson), so a curve looks
 * modern without inventing highs or lows that did not happen.
 */
export function smoothPath(points: { x: number; y: number }[]): string {
  const n = points.length;
  if (n === 0) return "";
  if (n < 3) return points.map((point, index) => `${index === 0 ? "M" : "L"}${point.x.toFixed(1)},${point.y.toFixed(1)}`).join(" ");
  const slopes: number[] = [];
  for (let index = 0; index < n - 1; index += 1) {
    const dx = points[index + 1].x - points[index].x;
    slopes.push(dx === 0 ? 0 : (points[index + 1].y - points[index].y) / dx);
  }
  const tangents = points.map((_, index) => {
    if (index === 0) return slopes[0];
    if (index === n - 1) return slopes[n - 2];
    const before = slopes[index - 1];
    const after = slopes[index];
    return before * after <= 0 ? 0 : (before + after) / 2;
  });
  for (let index = 0; index < n - 1; index += 1) {
    if (slopes[index] === 0) {
      tangents[index] = 0;
      tangents[index + 1] = 0;
      continue;
    }
    const a = tangents[index] / slopes[index];
    const b = tangents[index + 1] / slopes[index];
    const length = a * a + b * b;
    if (length > 9) {
      const scale = 3 / Math.sqrt(length);
      tangents[index] = scale * a * slopes[index];
      tangents[index + 1] = scale * b * slopes[index];
    }
  }
  let path = `M${points[0].x.toFixed(1)},${points[0].y.toFixed(1)}`;
  for (let index = 0; index < n - 1; index += 1) {
    const from = points[index];
    const to = points[index + 1];
    const third = (to.x - from.x) / 3;
    path += ` C${(from.x + third).toFixed(1)},${(from.y + tangents[index] * third).toFixed(1)} ${(to.x - third).toFixed(1)},${(to.y - tangents[index + 1] * third).toFixed(1)} ${to.x.toFixed(1)},${to.y.toFixed(1)}`;
  }
  return path;
}

/** Ends a sentence with one period even when the last word already ends with one ("8 p. m."). */
export function sentence(text: string): string {
  return text.endsWith(".") ? text : `${text}.`;
}

/** Rounded percent change against the period before, or null when there is nothing honest to compare with. */
export function percentChange(current: number, previous: number | null | undefined): number | null {
  if (previous == null || previous === 0) return null;
  return Math.round(((current - previous) * 100) / Math.abs(previous));
}

/** The mean of the values that carry data; zero when there are none. */
export function average(values: number[]): number {
  return values.length === 0 ? 0 : values.reduce((sum, value) => sum + value, 0) / values.length;
}

/** Each value's share of the total, in whole percent. */
export function shareOf(value: number, total: number): number {
  return total > 0 ? Math.round((value * 100) / total) : 0;
}
