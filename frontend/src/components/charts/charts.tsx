"use client";

import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { compactMoney, labelEvery, nearestIndex, niceTicks, smoothPath } from "@/domain/charts";
import { formatMoney } from "@/domain/money";

export interface Point {
  key: string;
  /** Short text under the axis. */
  tick: string;
  /** Full name in the tooltip and the table. */
  label: string;
  value: number;
  highlight?: boolean;
}

/** Width of the element, kept current as the layout changes. */
function useWidth<T extends HTMLElement>() {
  const ref = useRef<T>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const node = ref.current;
    if (!node) return;
    const observer = new ResizeObserver(([entry]) => setWidth(Math.floor(entry.contentRect.width)));
    observer.observe(node);
    return () => observer.disconnect();
  }, []);
  return [ref, width] as const;
}

/** The value leads and the name follows: the reader already knows the series and wants the number. */
function Tooltip({ x, y, width, label, value, children }: { x: number; y: number; width: number; label: string; value: string; children?: ReactNode }) {
  const left = Math.min(Math.max(x, 70), Math.max(70, width - 70));
  return (
    <div
      role="status"
      className="pointer-events-none absolute z-10 min-w-28 -translate-x-1/2 -translate-y-full rounded-lg bg-shelf-raised px-3 py-2 shadow-float"
      style={{ left, top: y - 10 }}
    >
      <p className="font-mono text-[15px] font-semibold tabular">{value}</p>
      <p className="mt-0.5 text-xs whitespace-nowrap text-ink-soft first-letter:uppercase">{label}</p>
      {children}
    </div>
  );
}

/** The same numbers as a table, for anyone who cannot read the picture. */
export function DataTable({ caption, rows, format = formatMoney }: { caption: string; rows: Point[]; format?: (value: number) => string }) {
  return (
    <details className="group mt-3 text-sm">
      <summary className="inline-flex cursor-pointer list-none items-center gap-1 text-[13px] text-ink-soft hover:text-ink">
        <span className="group-open:hidden">Ver los datos</span>
        <span className="hidden group-open:inline">Ocultar los datos</span>
      </summary>
      <table className="mt-2 w-full max-w-md text-left">
        <caption className="sr-only">{caption}</caption>
        <tbody>
          {rows.map((row) => (
            <tr key={row.key} className="border-b border-rule-soft last:border-b-0">
              <th scope="row" className="py-1.5 font-normal text-ink-soft first-letter:uppercase">
                {row.label}
              </th>
              <td className="py-1.5 text-right font-mono tabular">{format(row.value)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </details>
  );
}

/** One tab stop per chart: the arrows, Home and End walk its points, so the keyboard never has to cross every bar. */
function arrowKeys(last: number, setActive: (update: (index: number | null) => number | null) => void) {
  return (event: KeyboardEvent) => {
    if (event.key === "ArrowRight") setActive((index) => Math.min(last, (index ?? -1) + 1));
    else if (event.key === "ArrowLeft") setActive((index) => Math.max(0, (index ?? last + 1) - 1));
    else if (event.key === "Home") setActive(() => 0);
    else if (event.key === "End") setActive(() => last);
    else return;
    event.preventDefault();
  };
}

const HEIGHT = 220;
const PAD = { top: 12, right: 12, bottom: 28, left: 64 };

/**
 * Change over time as a thin line over a soft wash. A crosshair snaps to the nearest day under the pointer, and the
 * arrow keys walk the days for keyboard users.
 */
export function TrendChart({ title, points, format = formatMoney, axis = compactMoney }: { title: string; points: Point[]; format?: (value: number) => string; axis?: (value: number) => string }) {
  const [box, width] = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  const gradient = useId();
  const ticks = useMemo(() => niceTicks(Math.max(...points.map((point) => point.value), 0)), [points]);
  const top = ticks[ticks.length - 1] || 1;
  const plotWidth = Math.max(0, width - PAD.left - PAD.right);
  const plotHeight = HEIGHT - PAD.top - PAD.bottom;
  const x = (index: number) => PAD.left + (points.length <= 1 ? plotWidth / 2 : (index / (points.length - 1)) * plotWidth);
  const y = (value: number) => PAD.top + plotHeight - (value / top) * plotHeight;
  const line = smoothPath(points.map((point, index) => ({ x: x(index), y: y(point.value) })));
  const area = points.length > 0 ? `${line} L${x(points.length - 1).toFixed(1)},${y(0)} L${x(0).toFixed(1)},${y(0)} Z` : "";
  const every = labelEvery(points.length, plotWidth, 46);
  const last = points.length - 1;
  const shown = active ?? null;

  const onKey = arrowKeys(last, setActive);

  return (
    <figure className="min-w-0">
      <div ref={box} className="relative" onPointerLeave={() => setActive(null)}>
        {width > 0 && points.length > 0 && (
          <svg
            width={width}
            height={HEIGHT}
            role="img"
            aria-label={`${title}. Usa las flechas para recorrer los días.`}
            tabIndex={0}
            onKeyDown={onKey}
            onBlur={() => setActive(null)}
            onPointerMove={(event) => {
              const rect = event.currentTarget.getBoundingClientRect();
              setActive(nearestIndex(event.clientX - rect.left - PAD.left, points.length, plotWidth));
            }}
            className="block touch-pan-y rounded-md outline-offset-4"
          >
            <defs>
              <linearGradient id={gradient} x1="0" x2="0" y1="0" y2="1">
                <stop offset="0%" stopColor="var(--sign)" stopOpacity="0.16" />
                <stop offset="100%" stopColor="var(--sign)" stopOpacity="0" />
              </linearGradient>
            </defs>
            {ticks.map((tick) => (
              <g key={tick}>
                <line x1={PAD.left} x2={width - PAD.right} y1={y(tick)} y2={y(tick)} stroke="var(--rule-soft)" strokeWidth={1} />
                <text x={PAD.left - 10} y={y(tick)} dy="0.32em" textAnchor="end" className="fill-ink-faint font-mono text-[11px] tabular">
                  {axis(tick)}
                </text>
              </g>
            ))}
            <path d={area} fill={`url(#${gradient})`} />
            <path d={line} fill="none" stroke="var(--sign)" strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
            {points.map((point, index) =>
              index % every === 0 || index === last ? (
                <text key={point.key} x={x(index)} y={HEIGHT - 8} textAnchor={index === 0 && points.length > 1 ? "start" : index === last && points.length > 1 ? "end" : "middle"} className="fill-ink-faint text-[11px]">
                  {point.tick}
                </text>
              ) : null,
            )}
            {shown === null && points.length > 0 && <circle cx={x(last)} cy={y(points[last].value)} r={4} fill="var(--sign)" stroke="var(--counter)" strokeWidth={2} />}
            {shown !== null && (
              <g>
                <line x1={x(shown)} x2={x(shown)} y1={PAD.top} y2={PAD.top + plotHeight} stroke="var(--rule-strong)" strokeWidth={1} />
                <circle cx={x(shown)} cy={y(points[shown].value)} r={5} fill="var(--sign)" stroke="var(--counter)" strokeWidth={2} />
              </g>
            )}
          </svg>
        )}
        {shown !== null && points[shown] && <Tooltip x={x(shown)} y={y(points[shown].value)} width={width} label={points[shown].label} value={format(points[shown].value)} />}
      </div>
      <DataTable caption={title} rows={points} format={format} />
    </figure>
  );
}

/**
 * Amounts per slot (hours of the day) as thin columns: 4px rounded tops, square at the baseline. Highlighted columns
 * take the business color and the rest stay quiet, so the story is the highlight.
 */
export function ColumnChart({ title, points, format = formatMoney, axis = compactMoney, height = 200 }: { title: string; points: Point[]; format?: (value: number) => string; axis?: (value: number) => string; height?: number }) {
  const [box, width] = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  const bottom = 24;
  const left = 56;
  const ticks = niceTicks(Math.max(...points.map((point) => point.value), 0), 3);
  const max = ticks[ticks.length - 1] || 1;
  const inner = Math.max(0, width - left);
  const slot = points.length > 0 ? inner / points.length : 0;
  const bar = Math.max(4, Math.min(24, slot * 0.62));
  const plot = height - bottom - 10;
  const every = labelEvery(points.length, inner, 34);
  const yOf = (value: number) => height - bottom - (value / max) * plot;

  return (
    <figure className="min-w-0">
      <div ref={box} className="relative" onPointerLeave={() => setActive(null)}>
        {width > 0 && (
          <svg
            width={width}
            height={height}
            role="img"
            aria-label={`${title}. Usa las flechas para recorrer las columnas.`}
            tabIndex={0}
            onKeyDown={arrowKeys(points.length - 1, setActive)}
            onBlur={() => setActive(null)}
            className="block rounded-md outline-offset-4"
          >
            {ticks.map((tick) => (
              <g key={tick}>
                <line x1={left} x2={width} y1={yOf(tick)} y2={yOf(tick)} stroke={tick === 0 ? "var(--rule)" : "var(--rule-soft)"} strokeWidth={1} />
                <text x={left - 10} y={yOf(tick)} dy="0.32em" textAnchor="end" className="fill-ink-faint font-mono text-[11px] tabular">
                  {axis(tick)}
                </text>
              </g>
            ))}
            {points.map((point, index) => {
              const h = (point.value / max) * plot;
              const cx = left + slot * index + slot / 2;
              const r = Math.min(4, h);
              const start = cx - bar / 2;
              const topY = height - bottom - h;
              const path =
                h <= 0
                  ? ""
                  : `M${start},${height - bottom} V${topY + r} Q${start},${topY} ${start + r},${topY} H${start + bar - r} Q${start + bar},${topY} ${start + bar},${topY + r} V${height - bottom} Z`;
              const dim = active !== null && active !== index;
              return (
                <g key={point.key}>
                  {path && <path d={path} fill={point.highlight ? "var(--sign)" : "var(--series-muted)"} opacity={dim ? 0.45 : 1} className="transition-opacity duration-150" />}
                  {(index % every === 0 || point.highlight) && (
                    <text x={cx} y={height - 7} textAnchor="middle" className={`text-[11px] tabular ${point.highlight ? "fill-ink font-medium" : "fill-ink-faint"}`}>
                      {point.tick}
                    </text>
                  )}
                  <rect
                    x={left + slot * index}
                    y={0}
                    width={slot}
                    height={height - bottom}
                    fill="transparent"
                    aria-hidden
                    onPointerEnter={() => setActive(index)}
                  />
                </g>
              );
            })}
          </svg>
        )}
        {active !== null && points[active] && (
          <Tooltip x={left + slot * active + slot / 2} y={yOf(points[active].value)} width={width} label={points[active].label} value={format(points[active].value)} />
        )}
      </div>
      <DataTable caption={title} rows={points} format={format} />
    </figure>
  );
}

/** A ranking: names on the left, a thin bar against the leader, and the amount at the bar's tip. */
export function RankList({ title, rows, format = formatMoney, detail }: { title: string; rows: (Point & { detail?: string })[]; format?: (value: number) => string; detail?: boolean }) {
  const max = Math.max(...rows.map((row) => row.value), 0) || 1;
  return (
    <ol aria-label={title} className="space-y-1">
      {rows.map((row, index) => (
        <li key={row.key} className="group grid grid-cols-[1.5rem_minmax(0,1fr)_auto] items-center gap-x-3 rounded-md px-1 py-1.5 transition-colors hover:bg-shelf">
          <span className="font-mono text-xs text-ink-faint tabular">{index + 1}</span>
          <span className="min-w-0">
            <span className="flex flex-col sm:flex-row sm:items-baseline sm:justify-between sm:gap-3">
              <span className="truncate text-sm font-medium">{row.label}</span>
              {detail && row.detail && <span className="text-xs text-ink-soft sm:shrink-0">{row.detail}</span>}
            </span>
            <span className="mt-1.5 block h-1.5 w-full rounded-full bg-well">
              <span
                className={`block h-full rounded-full transition-[width] duration-500 ${index === 0 ? "bg-sign" : "bg-series-muted group-hover:bg-ink-faint"}`}
                style={{ width: `${Math.max(2, (row.value / max) * 100)}%` }}
              />
            </span>
          </span>
          <span className="font-mono text-sm font-semibold tabular">{format(row.value)}</span>
        </li>
      ))}
    </ol>
  );
}

/** A small trend line for a figure: the shape of the period, not its values. */
export function Sparkline({ values, label }: { values: number[]; label: string }) {
  if (values.length < 2) return null;
  const width = 96;
  const height = 28;
  const max = Math.max(...values) || 1;
  const step = width / (values.length - 1);
  const d = values.map((value, index) => `${index === 0 ? "M" : "L"}${(index * step).toFixed(1)},${(height - 3 - (value / max) * (height - 6)).toFixed(1)}`).join(" ");
  const lastY = height - 3 - (values[values.length - 1] / max) * (height - 6);
  return (
    <svg width={width} height={height} role="img" aria-label={label} className="overflow-visible">
      <path d={d} fill="none" stroke="var(--ink-faint)" strokeWidth={1.5} strokeLinejoin="round" strokeLinecap="round" />
      <circle cx={width} cy={lastY} r={3} fill="var(--sign)" stroke="var(--counter)" strokeWidth={1.5} />
    </svg>
  );
}
