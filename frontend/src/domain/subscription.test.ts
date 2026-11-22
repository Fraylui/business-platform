import { describe, expect, it } from "vitest";
import { noticeText } from "./subscription";

const notice = (
  status: "TRIAL" | "ACTIVE" | "DUE_SOON" | "GRACE" | "OVERDUE" | "SUSPENDED",
  daysLeft: number,
) => ({
  status,
  coveredUntil: "2026-12-20",
  daysLeft,
  priceCents: 4900,
});

describe("subscription notice", () => {
  it("stays quiet while all is well", () => {
    expect(noticeText(notice("ACTIVE", 20))).toBeNull();
    expect(noticeText(notice("TRIAL", 10))).toBeNull();
  });

  it("warns as the paid day nears and after it", () => {
    expect(noticeText(notice("TRIAL", 3))?.tone).toBe("calm");
    expect(noticeText(notice("DUE_SOON", 2))?.text).toContain("vence el");
    expect(noticeText(notice("DUE_SOON", 0))?.text).toContain("vence hoy");
    expect(noticeText(notice("GRACE", -2))?.tone).toBe("warn");
    expect(noticeText(notice("OVERDUE", -9))?.tone).toBe("danger");
    expect(noticeText(notice("SUSPENDED", -20))?.text).toContain(
      "Tus datos están guardados",
    );
  });
});
