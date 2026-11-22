import type { AutomationRule, AutomationRuleRequest } from "@/lib/api";

/** A rule the owner turns on in one tap, sometimes with an amount to choose. */
export interface RuleTemplate {
  key: string;
  name: string;
  detail: string;
  /** The amount the owner picks, in cents, when the rule compares one. */
  amount?: { label: string; defaultCents: number };
  build: (amountCents: number) => AutomationRuleRequest;
}

export const RULE_TEMPLATES: RuleTemplate[] = [
  {
    key: "cash-difference",
    name: "Caja descuadrada",
    detail: "Te avisa cuando una caja cierra con dinero de más o de menos.",
    amount: { label: "Desde una diferencia de", defaultCents: 1000 },
    build: (cents) => ({
      name: "Caja descuadrada",
      trigger: "CASH_CLOSED",
      enabled: true,
      conditions: [{ fact: "DIFFERENCE", operator: "AT_LEAST_ABSOLUTE", value: String(cents) }],
    }),
  },
  {
    key: "big-sale",
    name: "Venta grande",
    detail: "Te avisa de cada venta que pase un monto.",
    amount: { label: "Ventas mayores a", defaultCents: 50000 },
    build: (cents) => ({
      name: "Venta grande",
      trigger: "SALE_COMPLETED",
      enabled: true,
      conditions: [{ fact: "TOTAL", operator: "GREATER_THAN", value: String(cents) }],
    }),
  },
  {
    key: "voided-sale",
    name: "Venta anulada",
    detail: "Te avisa cada vez que alguien anula una venta.",
    build: () => ({ name: "Venta anulada", trigger: "SALE_VOIDED", enabled: true, conditions: [] }),
  },
  {
    key: "money-back",
    name: "Devolución en dinero",
    detail: "Te avisa cuando se devuelve plata por una devolución.",
    build: () => ({ name: "Devolución en dinero", trigger: "RETURN_RECORDED", enabled: true, conditions: [{ fact: "REFUND", operator: "GREATER_THAN", value: "0" }] }),
  },
  {
    key: "offline-sale",
    name: "Venta sin internet",
    detail: "Te avisa cuando llega una venta que se hizo sin conexión.",
    build: () => ({ name: "Venta sin internet", trigger: "SALE_COMPLETED", enabled: true, conditions: [{ fact: "OFFLINE", operator: "EQUALS", value: "true" }] }),
  },
];

/** Whether a rule like this one is already on, so the same template is not offered twice. */
export function hasTemplate(rules: AutomationRule[], template: RuleTemplate): boolean {
  const sample = template.build(template.amount?.defaultCents ?? 0);
  return rules.some(
    (rule) =>
      rule.trigger === sample.trigger &&
      rule.conditions.length === (sample.conditions?.length ?? 0) &&
      rule.conditions.every((condition, index) => condition.fact === sample.conditions?.[index]?.fact && condition.operator === sample.conditions?.[index]?.operator),
  );
}

/** The same rule as a request, to switch it on or off without touching the rest. */
export function asRequest(rule: AutomationRule, enabled: boolean): AutomationRuleRequest {
  return { name: rule.name, trigger: rule.trigger, conditions: rule.conditions, action: rule.action, enabled };
}
