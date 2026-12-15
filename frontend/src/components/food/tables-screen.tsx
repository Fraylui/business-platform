"use client";

import { Plus, ShoppingBag } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { BranchPicker, Loading, Notice, Page, PageHeader, Unavailable } from "@/components/ui/page";
import { elapsedLabel, minutesSince, tableStatusLabel } from "@/domain/food";
import { formatMoney } from "@/domain/money";
import { api, errorMessage, type Branch, type DiningTable, type MyAccess, type Order } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { useLiveChanges } from "@/state/live-changes";
import { OrderSheet } from "./order-sheet";

const ORDER_CHANGES = ["order.opened", "order.round", "order.ready", "order.charged", "order.line-voided", "order.moved", "order.cancelled"];

const STATUS_STYLE: Record<DiningTable["status"], string> = {
  FREE: "border-rule-strong bg-counter",
  OPEN: "border-notebook bg-shelf",
  TO_CHARGE: "border-stamp bg-shelf",
};

export function TablesScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Tables key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

interface Place {
  access: MyAccess;
  branches: Branch[];
  abilities: string[];
}

function Tables({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [place, setPlace] = useState<Place | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [tables, setTables] = useState<DiningTable[] | null>(null);
  const [takeaway, setTakeaway] = useState<Order[]>([]);
  const [opened, setOpened] = useState<Order | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());
  const [customerName, setCustomerName] = useState("");

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId), api.capabilities(businessId)]).then(
      ([access, branches, capabilities]) => {
        if (!active) return;
        const mine = branches.filter((branch) => access.owner || access.allBranches || access.branchIds.includes(branch.id));
        setPlace({ access, branches: mine, abilities: capabilities.enabled });
        setBranchId((mine.find((branch) => branch.main) ?? mine[0])?.id ?? null);
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const usesTables = place?.abilities.includes("TABLE_SERVICE") ?? false;
  const usesTakeaway = place?.abilities.includes("TAKEAWAY_ORDERS") ?? false;

  const [revision, setRevision] = useState(0);
  const reload = () => setRevision((value) => value + 1);

  useEffect(() => {
    if (!branchId) return;
    let active = true;
    Promise.all([usesTables ? api.tables(businessId, branchId) : Promise.resolve([]), api.openOrders(businessId, branchId)]).then(
      ([nextTables, open]) => {
        if (!active) return;
        setTables(nextTables);
        setTakeaway(open.filter((order) => order.takeawayNumber != null));
        setNow(Date.now());
      },
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, usesTables, revision]);

  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), 30_000);
    return () => window.clearInterval(id);
  }, []);

  useLiveChanges(businessId, ORDER_CHANGES, (change) => {
    if (change.branchId === branchId) reload();
  });

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure && !tables) return <Page><FormProblem message={failure} /></Page>;
  if (!place || !branchId) return <Page><Loading /></Page>;
  if (!usesTables && !usesTakeaway) {
    return <Unavailable title="Mesas" detail="Activa las mesas o los pedidos para llevar en Ajustes, en Comida." />;
  }

  const openTable = async (table: DiningTable) => {
    try {
      setOpened(
        table.orderId
          ? await api.order(businessId, table.orderId)
          : await api.openOrder(businessId, { branchId, tableId: table.id, takeaway: false }, crypto.randomUUID()),
      );
    } catch (reason) {
      setNotice(errorMessage(reason));
      reload();
    }
  };

  const newTakeaway = async () => {
    try {
      setOpened(await api.openOrder(businessId, { branchId, takeaway: true, customerName: customerName.trim() || undefined }, crypto.randomUUID()));
      setCustomerName("");
      reload();
    } catch (reason) {
      setNotice(errorMessage(reason));
    }
  };

  const title = (order: Order) =>
    order.tableName ?? `Para llevar N.° ${order.takeawayNumber}${order.customerName ? ` · ${order.customerName}` : ""}`;

  return (
    <Page>
      <PageHeader area="Operación" title="Mesas" lead="Toca una mesa para tomar el pedido, mandarlo a cocina y cobrar.">
        {usesTakeaway && (
          <input
            aria-label="Nombre para llamar al cliente"
            placeholder="Nombre (para llevar)"
            maxLength={60}
            value={customerName}
            onChange={(event) => setCustomerName(event.target.value)}
            className="h-11 w-44 rounded-xl border border-rule-strong px-3"
          />
        )}
        {usesTakeaway && (
          <button type="button" onClick={() => void newTakeaway()} className="flex h-11 items-center gap-2 rounded-xl bg-sign px-4 font-semibold text-on-sign">
            <Plus className="size-4" aria-hidden />
            Para llevar
          </button>
        )}
      </PageHeader>

      {place.branches.length > 1 && <BranchPicker branches={place.branches} value={branchId} onChange={setBranchId} />}

      {!tables ? (
        <Loading shape="list" />
      ) : (
        <>
          {usesTables && (
            <ul className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5" aria-label="Mesas">
              {tables.map((table) => (
                <li key={table.id}>
                  <button
                    type="button"
                    onClick={() => void openTable(table)}
                    className={`flex min-h-28 w-full flex-col justify-between rounded-2xl border-2 p-4 text-left transition-colors hover:border-ink ${STATUS_STYLE[table.status]}`}
                  >
                    <span className="font-display text-lg font-semibold">{table.name}</span>
                    <span className="text-sm font-semibold">{tableStatusLabel(table.status)}</span>
                    {table.openedAt && (
                      <span className="text-sm text-ink-mid">
                        {elapsedLabel(minutesSince(table.openedAt, now))}
                        {table.waiterName ? ` · ${table.waiterName}` : ""}
                      </span>
                    )}
                  </button>
                </li>
              ))}
            </ul>
          )}

          {usesTakeaway && (
            <section aria-label="Para llevar" className="mt-8">
              <h2 className="font-display text-base font-semibold">Para llevar</h2>
              {takeaway.length === 0 ? (
                <p className="py-3 text-ink-mid">No hay pedidos para llevar abiertos.</p>
              ) : (
                <ul className="mt-2 divide-y divide-rule-soft">
                  {takeaway.map((order) => (
                    <li key={order.id}>
                      <button type="button" onClick={() => setOpened(order)} className="flex min-h-12 w-full items-center gap-3 py-3 text-left hover:bg-shelf sm:-mx-3 sm:px-3">
                        <ShoppingBag className="size-4 text-ink-mid" aria-hidden />
                        <span className="min-w-0 flex-1 truncate font-medium">{title(order)}</span>
                        <span className="tabular-nums">{formatMoney(order.openTotalCents)}</span>
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          )}
        </>
      )}

      <Notice message={notice} />

      <Sheet open={opened !== null} title={opened ? `${title(opened)} · ${opened.code}` : "Cuenta"} onClose={() => { setOpened(null); reload(); }}>
        {opened && (
          <OrderSheet
            key={opened.id}
            businessId={businessId}
            tradeName={tradeName}
            branchId={branchId}
            access={place.access}
            abilities={place.abilities}
            order={opened}
            onChanged={(next, message) => {
              setOpened(next.status === "OPEN" ? next : null);
              if (message) setNotice(message);
              reload();
            }}
          />
        )}
      </Sheet>
    </Page>
  );
}
