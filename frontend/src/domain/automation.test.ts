import { describe, expect, it } from "vitest";
import type { AutomationRule } from "@/lib/api";
import { asRequest, hasTemplate, RULE_TEMPLATES } from "./automation";

const template = (key: string) => RULE_TEMPLATES.find((item) => item.key === key)!;

describe("rule templates", () => {
  it("builds a rule with the amount the owner chose", () => {
    expect(template("big-sale").build(80000).conditions).toEqual([{ fact: "TOTAL", operator: "GREATER_THAN", value: "80000" }]);
  });

  it("knows a template is already on, whatever amount it uses", () => {
    const on: AutomationRule = {
      id: "r1",
      name: "Venta grande",
      trigger: "SALE_COMPLETED",
      action: "NOTIFY",
      enabled: true,
      version: 0,
      summary: "",
      conditions: [{ fact: "TOTAL", operator: "GREATER_THAN", value: "99900" }],
    };
    expect(hasTemplate([on], template("big-sale"))).toBe(true);
    expect(hasTemplate([on], template("offline-sale"))).toBe(false);
    expect(asRequest(on, false)).toMatchObject({ enabled: false, name: "Venta grande" });
  });
});
