import { describe, expect, it } from "vitest";
import { canSendAndReceive, receiveDraft, receiveProblem, TRANSFER_NOTICE, transferPrintModel, transferStatusLabel } from "./transfers";
import type { MyAccess, Transfer } from "@/lib/api";

function transfer(overrides: Partial<Transfer> = {}): Transfer {
  return {
    id: "t1",
    number: 1,
    code: "T-000001",
    fromBranchId: "centro",
    fromBranchName: "Centro",
    toBranchId: "mercado",
    toBranchName: "Mercado",
    status: "IN_TRANSIT",
    note: "Lo lleva Juan",
    sentByName: "Ana Quispe",
    sentAt: "2026-11-26T15:00:00Z",
    closedByName: "",
    closedAt: "",
    valueCents: 1200,
    lines: [
      {
        id: "l1",
        productId: "p1",
        variantId: "v1",
        presentationId: "u",
        productName: "Clavos",
        variantName: "Única",
        presentationName: "Caja",
        quantity: 10_000,
        receivedQuantity: undefined as unknown as number,
        reason: "",
        serials: [],
        missingSerials: [],
      },
      {
        id: "l2",
        productId: "p2",
        variantId: "v2",
        presentationId: "u2",
        productName: "Celular",
        variantName: "Única",
        presentationName: "Unidad",
        quantity: 2_000,
        receivedQuantity: undefined as unknown as number,
        reason: "",
        serials: ["S-1", "S-2"],
        missingSerials: [],
      },
    ],
    ...overrides,
  };
}

function access(overrides: Partial<MyAccess> = {}): MyAccess {
  return { businessId: "b", owner: false, permissions: { STOCK_TRANSFER: "BRANCH" }, limits: {}, branchIds: ["centro"], allBranches: false, ...overrides } as MyAccess;
}

describe("transfers", () => {
  it("names every status", () => {
    expect(transferStatusLabel("IN_TRANSIT")).toBe("En camino");
    expect(transferStatusLabel("RECEIVED")).toBe("Recibido");
    expect(transferStatusLabel("RECEIVED_SHORT")).toBe("Recibido con diferencia");
    expect(transferStatusLabel("CANCELLED")).toBe("Cancelado");
  });

  it("draftStartsWithEverythingSent", () => {
    const draft = receiveDraft(transfer());
    expect(draft).toEqual([
      { lineId: "l1", name: "Clavos", sent: 10_000, received: "10", reason: "", serials: [], arrivedSerials: [] },
      { lineId: "l2", name: "Celular", sent: 2_000, received: "2", reason: "", serials: ["S-1", "S-2"], arrivedSerials: ["S-1", "S-2"] },
    ]);
  });

  it("shortLineNeedsReason", () => {
    const draft = receiveDraft(transfer());
    draft[0].received = "9";
    expect(receiveProblem(draft)).toBe("Di en pocas palabras por qué llegó menos de Clavos.");
    draft[0].reason = "Se rompió";
    expect(receiveProblem(draft)).toBeNull();
  });

  it("cannotReceiveMoreThanSent", () => {
    const draft = receiveDraft(transfer());
    draft[0].received = "11";
    expect(receiveProblem(draft)).toBe("No se puede recibir más de lo que se envió.");
  });

  it("serials that arrived set the quantity", () => {
    const draft = receiveDraft(transfer());
    draft[1].arrivedSerials = ["S-2"];
    draft[1].reason = "No vino";
    expect(receiveProblem(draft)).toBeNull();
  });

  it("printModelHasNoticeAndNoCosts", () => {
    const model = transferPrintModel(transfer(), "Ferretería El Maestro");
    expect(model.notice).toBe(TRANSFER_NOTICE);
    expect(TRANSFER_NOTICE).toBe("Documento interno de traslado. No reemplaza a la guía de remisión.");
    expect(model.title).toBe("Traslado T-000001");
    expect(model.route).toBe("De Centro a Mercado");
    expect(model.lines[0]).toEqual({ description: "Clavos (Caja)", sent: "10", received: null, detail: null });
    expect(model.lines[1].detail).toBe("Series: S-1, S-2");
    expect(JSON.stringify(model)).not.toContain("12.00");
  });

  it("a received transfer shows what arrived and why less did", () => {
    const received = transfer({ status: "RECEIVED_SHORT" });
    received.lines[0] = { ...received.lines[0], receivedQuantity: 9_000, reason: "Se rompió" };
    expect(transferPrintModel(received, "X").lines[0]).toMatchObject({ received: "9", detail: "Llegó 9: Se rompió" });
  });

  it("sendAndReceiveNeedsBothBranches", () => {
    expect(canSendAndReceive(access(), "centro", "mercado")).toBe(false);
    expect(canSendAndReceive(access({ branchIds: ["centro", "mercado"] }), "centro", "mercado")).toBe(true);
    expect(canSendAndReceive(access({ owner: true, branchIds: [] }), "centro", "mercado")).toBe(true);
    expect(canSendAndReceive(access({ permissions: { STOCK_TRANSFER: "ALL" }, branchIds: [] }), "centro", "mercado")).toBe(true);
  });
});
