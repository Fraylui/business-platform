"use client";

import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { BranchPicker, Empty, Loading, Notice, Page, PageHeader, Unavailable } from "@/components/ui/page";
import { elapsedLabel, LATE_MINUTES, minutesSince } from "@/domain/food";
import { api, errorMessage, type Branch, type KitchenRound, type MyAccess } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { useLiveChanges } from "@/state/live-changes";

const KITCHEN_CHANGES = ["order.round", "order.ready", "order.line-voided", "order.charged"];

export function KitchenScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Kitchen key={business.id} businessId={business.id} />}
    </div>
  );
}

function units(thousandths: number): string {
  return (thousandths / 1000).toLocaleString("es-PE", { maximumFractionDigits: 3 });
}

function Kitchen({ businessId }: { businessId: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [rounds, setRounds] = useState<KitchenRound[] | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => {
        if (!active) return;
        const mine = branches.filter((branch) => access.owner || access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: mine });
        setBranchId((mine.find((branch) => branch.main) ?? mine[0])?.id ?? null);
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const allowed = place !== null && (place.access.owner || "KITCHEN_VIEW" in place.access.permissions);

  const [revision, setRevision] = useState(0);

  useEffect(() => {
    if (!branchId || !allowed) return;
    let active = true;
    api.kitchen(businessId, branchId).then(
      (next) => {
        if (!active) return;
        setRounds(next);
        setNow(Date.now());
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, allowed, revision]);

  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), 30_000);
    return () => window.clearInterval(id);
  }, []);

  useLiveChanges(businessId, KITCHEN_CHANGES, (change) => {
    if (change.branchId === branchId) setRevision((value) => value + 1);
  });

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure && !rounds) return <Page><FormProblem message={failure} /></Page>;
  if (!place) return <Page><Loading /></Page>;
  if (!allowed) return <Unavailable title="Cocina" detail="Tu rol no ve la cocina. El dueño puede darte el permiso en Equipo." />;

  const ready = async (round: KitchenRound) => {
    try {
      await api.roundReady(businessId, round.orderId, round.round);
      setRounds((current) => current?.filter((item) => !(item.orderId === round.orderId && item.round === round.round)) ?? null);
      setNotice(`${round.tableName ?? `Para llevar N.° ${round.takeawayNumber}`} listo.`);
    } catch (reason) {
      setNotice(errorMessage(reason));
    }
  };

  return (
    <Page>
      <PageHeader area="Operación" title="Cocina" lead="Lo que falta preparar, lo más antiguo primero." />
      {place.branches.length > 1 && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
      {!rounds ? (
        <Loading shape="list" />
      ) : rounds.length === 0 ? (
        <Empty title="Todo listo" detail="Cuando un mozo mande un pedido, aparecerá aquí al instante." />
      ) : (
        <ul className="mt-4 grid gap-3 sm:grid-cols-2 xl:grid-cols-3" aria-label="Pedidos por preparar">
          {rounds.map((round) => {
            const minutes = minutesSince(round.sentAt, now);
            const late = minutes >= LATE_MINUTES;
            return (
              <li key={`${round.orderId}-${round.round}`} className={`flex flex-col rounded-2xl border-2 p-4 ${late ? "border-warn" : "border-rule-strong"}`}>
                <div className="flex items-baseline justify-between gap-2">
                  <h2 className="font-display text-xl font-semibold">
                    {round.tableName ?? `Para llevar N.° ${round.takeawayNumber}`}
                  </h2>
                  <span className={`text-sm font-semibold ${late ? "text-warn" : "text-ink-mid"}`}>
                    {elapsedLabel(minutes)}
                    {late ? " · demorado" : ""}
                  </span>
                </div>
                <p className="text-sm text-ink-mid">
                  {round.orderCode} · ronda {round.round}
                  {round.customerName ? ` · ${round.customerName}` : ""}
                  {round.waiterName ? ` · ${round.waiterName}` : ""}
                </p>
                <ul className="mt-3 flex-1 space-y-1.5 text-lg">
                  {round.lines.map((line) => (
                    <li key={line.id}>
                      <span className="font-semibold tabular-nums">{units(line.quantity)}</span> {line.name}
                      {line.note && <span className="block text-base font-semibold text-warn">{line.note}</span>}
                    </li>
                  ))}
                </ul>
                <button type="button" onClick={() => void ready(round)} className="mt-4 h-12 rounded-xl bg-sign font-semibold text-on-sign">
                  Listo
                </button>
              </li>
            );
          })}
        </ul>
      )}
      <Notice message={notice} />
    </Page>
  );
}
