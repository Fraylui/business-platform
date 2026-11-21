"use client";

import { ArrowLeft } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { BranchPicker, Empty, Loading, Notice, Page, PageHeader, Unavailable } from "@/components/ui/page";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type MarginList } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { useBranchPlace } from "@/state/branch-place";

const TARGETS = [15, 20, 30] as const;

export function MarginsScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Margins key={business.id} businessId={business.id} />}
    </div>
  );
}

function Margins({ businessId }: { businessId: string }) {
  const { place, branchId, setBranchId, can, failure: placeFailure } = useBranchPlace(businessId);
  const [target, setTarget] = useState<number>(20);
  const [revision, setRevision] = useState(0);
  const [list, setList] = useState<{ key: string; value: MarginList } | null>(null);
  const [failure, setFailure] = useState<{ key: string; message: string } | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [saving, setSaving] = useState<string | null>(null);
  const seesCosts = can("COST_VIEW");
  const key = `${branchId}|${target}|${revision}`;

  useEffect(() => {
    if (!branchId || !seesCosts) return;
    let active = true;
    api.thinMargins(businessId, branchId, target).then(
      (value) => active && setList({ key: `${branchId}|${target}|${revision}`, value }),
      (reason: unknown) => active && setFailure({ key: `${branchId}|${target}|${revision}`, message: errorMessage(reason) }),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, target, revision, seesCosts]);

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 2800);
    return () => window.clearTimeout(timer);
  }, [notice]);

  if (placeFailure) return <Page><FormProblem message={placeFailure} /></Page>;
  if (!place) return <Page><Loading /></Page>;
  if (!seesCosts) return <Unavailable title="Márgenes" detail="Tu rol no ve los costos de la mercadería." />;

  async function applyPrice(item: MarginList["items"][number]) {
    setSaving(item.presentationId);
    try {
      await api.changePresentationPrice(businessId, item.productId, item.presentationId, item.priceCents, item.suggestedPriceCents);
      setNotice(`${item.name} ahora se vende a ${formatMoney(item.suggestedPriceCents)}`);
      setRevision((value) => value + 1);
    } catch (reason) {
      setNotice(errorMessage(reason));
      setRevision((value) => value + 1);
    } finally {
      setSaving(null);
    }
  }

  const shown = list?.key === key ? list.value : null;
  // Only the answer to what is on screen counts: an old failure never sticks once another choice loads.
  const failed = failure?.key === key ? failure.message : null;
  return (
    <Page measure="reading">
      <Link href="/productos" className="inline-flex h-10 items-center gap-1.5 text-sm font-medium text-ink-soft hover:text-ink">
        <ArrowLeft className="size-4" aria-hidden />
        Productos
      </Link>
      <PageHeader area="Catálogo" title="Márgenes" lead="Los precios que dejan poco sobre lo que te costó la mercadería, y el precio que lo arregla.">
        {place.branches.length > 1 && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}
      </PageHeader>

      <div className="mt-6 flex flex-wrap items-center gap-3">
        <span className="text-sm text-ink-soft">Quiero ganar al menos</span>
        <div role="group" aria-label="Margen que quieres" className="flex rounded-lg bg-well p-0.5">
          {TARGETS.map((option) => (
            <button
              key={option}
              type="button"
              aria-pressed={target === option}
              onClick={() => setTarget(option)}
              className={`h-8 rounded-md px-3 text-sm transition-colors ${target === option ? "bg-shelf-raised font-medium text-ink shadow-lift" : "text-ink-soft hover:text-ink"}`}
            >
              {option} %
            </button>
          ))}
        </div>
      </div>
      <FormProblem message={failed} />

      {failed ? null : !shown ? (
        <Loading shape="list" />
      ) : shown.items.length === 0 ? (
        <Empty title="Tus precios están bien" detail={`Todo lo que tiene stock deja al menos ${target} % sobre su costo.`} />
      ) : (
        <ul className="mt-6 divide-y divide-rule-soft">
          {shown.items.map((item) => {
            const losing = item.marginPercent < 0;
            return (
              <li key={item.presentationId} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 py-3">
                <span className="min-w-0">
                  <span className="block truncate font-medium">{item.name}</span>
                  <span className="block text-[13px] text-ink-soft">
                    Lo vendes a <span className="font-mono tabular">{formatMoney(item.priceCents)}</span> y te cuesta{" "}
                    <span className="font-mono tabular">{formatMoney(item.costCents)}</span> ·{" "}
                    <span className={losing ? "font-semibold text-danger" : "font-medium text-warn"}>{losing ? "pierdes plata" : `ganas ${item.marginPercent} %`}</span>
                  </span>
                </span>
                {can("PRICE_CHANGE") ? (
                  <button
                    type="button"
                    disabled={saving !== null}
                    onClick={() => void applyPrice(item)}
                    className="inline-flex h-10 shrink-0 items-center rounded-lg border border-rule-strong px-3 text-sm font-semibold transition-colors hover:border-ink disabled:opacity-60"
                  >
                    {saving === item.presentationId ? "Cambiando" : `Vender a ${formatMoney(item.suggestedPriceCents)}`}
                  </button>
                ) : (
                  <span className="shrink-0 text-sm text-ink-soft">Sugerido {formatMoney(item.suggestedPriceCents)}</span>
                )}
              </li>
            );
          })}
        </ul>
      )}
      <Notice message={notice} />
    </Page>
  );
}
