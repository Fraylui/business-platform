import type { AccessScope, LimitKey, Permission } from "@/lib/api";

export const permissionGroups: { title: string; permissions: { key: Permission; label: string }[] }[] = [
  {
    title: "Ventas",
    permissions: [
      { key: "SALES_SELL", label: "Puede vender y cobrar" },
      { key: "DISCOUNT_APPLY", label: "Puede dar descuentos" },
      { key: "SALES_MISC_ITEM", label: "Puede vender productos no registrados" },
      { key: "SALES_VOID", label: "Puede anular y devolver ventas" },
      { key: "CREDIT_AUTHORIZE", label: "Puede autorizar fiado" },
    ],
  },
  {
    title: "Caja",
    permissions: [
      { key: "CASH_OPERATE", label: "Puede abrir y cerrar caja" },
      { key: "CASH_VIEW", label: "Puede ver la caja" },
    ],
  },
  {
    title: "Productos y compras",
    permissions: [
      { key: "PRODUCT_MANAGE", label: "Puede crear y editar productos" },
      { key: "PRICE_CHANGE", label: "Puede cambiar precios" },
      { key: "COST_VIEW", label: "Puede ver costos y ganancia" },
      { key: "STOCK_ADJUST", label: "Puede ajustar el stock" },
      { key: "PURCHASE_REGISTER", label: "Puede registrar compras" },
      { key: "PURCHASE_VIEW", label: "Puede ver compras" },
    ],
  },
  {
    title: "Comisiones",
    permissions: [
      { key: "COMMISSION_VIEW", label: "Puede ver las comisiones de todos" },
      { key: "COMMISSION_MANAGE", label: "Puede fijar y pagar comisiones" },
    ],
  },
  {
    title: "Administración",
    permissions: [
      { key: "REPORT_VIEW", label: "Puede ver reportes" },
      { key: "STAFF_MANAGE", label: "Puede gestionar el equipo" },
      { key: "BUSINESS_CONFIGURE", label: "Puede configurar el negocio" },
      { key: "DATA_EXPORT", label: "Puede exportar datos" },
    ],
  },
];

export const scopeLabels: Record<AccessScope, string> = {
  ALL: "Todo",
  BRANCH: "Su sucursal",
  OWN: "Solo lo suyo",
};

export const limitFields: { key: LimitKey; label: string; unit: "percent" | "money" | "units" }[] = [
  { key: "DISCOUNT_PERCENT", label: "Descuento máximo", unit: "percent" },
  { key: "VOID_CENTS", label: "Anulación máxima", unit: "money" },
  { key: "CREDIT_CENTS", label: "Fiado máximo", unit: "money" },
  { key: "STOCK_ADJUST_UNITS", label: "Ajuste de stock máximo", unit: "units" },
];

const STORAGE_FACTOR: Record<"percent" | "money" | "units", number> = { percent: 1, money: 100, units: 1000 };

export function toDisplayLimit(value: number | undefined, unit: "percent" | "money" | "units"): string {
  return value === undefined ? "" : String(value / STORAGE_FACTOR[unit]);
}

export function toStoredLimit(value: string, unit: "percent" | "money" | "units"): number {
  return Math.round(Number.parseFloat(value.replace(",", ".")) * STORAGE_FACTOR[unit]);
}
