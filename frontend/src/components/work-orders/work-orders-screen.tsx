"use client";

import { LoaderCircle, Wrench } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { formatDate, todayInPeru } from "@/domain/inventory";
import { formatMoney } from "@/domain/money";
import { STATUS_LABELS } from "@/domain/work-orders";
import { api, errorMessage, type Branch, type MyAccess, type WorkOrder, type WorkOrderRow } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { ReceiveForm } from "./receive-form";
import { WorkOrderCard, type Person } from "./work-order-card";

const STATUS_TONE: Record<WorkOrderRow["status"], string> = {
  RECEIVED: "text-ink-mid",
  QUOTED: "font-semibold text-warn",
  IN_PROGRESS: "font-semibold text-ink",
  READY: "font-semibold text-paper-stamp",
  DELIVERED: "text-ink-soft",
  CANCELLED: "text-ink-soft",
};

export function WorkOrdersScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <WorkOrders key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

interface Place {
  access: MyAccess;
  branches: Branch[];
  enabled: boolean;
  me: Person;
  people: Person[];
}

function WorkOrders({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [place, setPlace] = useState<Place | null>(null);
  const [branchId, setBranchId] = useState<string | null>(null);
  const [rows, setRows] = useState<{ key: string; list: WorkOrderRow[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [receiving, setReceiving] = useState(false);
  const [opened, setOpened] = useState<WorkOrder | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId), api.capabilities(businessId), api.me(), api.staff(businessId).catch(() => [])]).then(
      ([access, branches, capabilities, me, staff]) => {
        if (!active) return;
        const allowed = branches.filter((branch) => access.allBranches || access.branchIds.includes(branch.id));
        const self = { personId: me.person.id, name: [me.person.firstNames, me.person.paternalSurname].filter(Boolean).join(" ") };
        const people = staff
          .filter((member) => member.status === "active")
          .map((member) => ({ personId: member.personId, name: [member.firstNames, member.paternalSurname].filter(Boolean).join(" ") }));
        setPlace({
          access,
          branches: allowed,
          enabled: capabilities.enabled.includes("WORK_ORDERS"),
          me: self,
          people: people.some((person) => person.personId === self.personId) ? people : [self, ...people],
        });
        setBranchId((allowed.find((branch) => branch.main) ?? allowed[0])?.id ?? null);
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const key = `${branchId}|${revision}`;
  useEffect(() => {
    if (!branchId || !place?.enabled) return;
    let active = true;
    api.workOrders(businessId, branchId).then(
      (list) => {
        if (active) setRows({ key, list });
      },
      (reason: unknown) => {
        if (active) setFailure(errorMessage(reason));
      },
    );
    return () => {
      active = false;
    };
  }, [businessId, branchId, place?.enabled, key]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure && !rows) return <main className="mx-auto max-w-3xl px-4 py-8"><FormProblem message={failure} /></main>;
  if (!place) return <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />;
  if (!place.enabled) {
    return (
      <main className="grid min-h-[60dvh] place-items-center px-4 text-center">
        <div>
          <p className="font-display text-2xl font-semibold tracking-tight">Sin órdenes de trabajo</p>
          <p className="mx-auto mt-2 max-w-sm text-ink-mid">Se activan en Productos, en las funciones del negocio.</p>
        </div>
      </main>
    );
  }
  const shown = rows?.key === key ? rows.list : null;
  const open = shown?.filter((row) => row.status !== "DELIVERED" && row.status !== "CANCELLED") ?? [];
  const closed = shown?.filter((row) => row.status === "DELIVERED" || row.status === "CANCELLED") ?? [];
  const ready = open.filter((row) => row.status === "READY").length;
  const today = todayInPeru();

  const show = async (id: string) => {
    try {
      setOpened(await api.workOrder(businessId, id));
    } catch (reason) {
      setNotice(errorMessage(reason));
    }
  };

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Operación</p>
          <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">Órdenes</h1>
        </div>
        <div className="flex flex-wrap items-end gap-2">
          {place.branches.length > 1 && (
            <label className="text-sm font-semibold">
              Sucursal
              <select
                value={branchId ?? ""}
                onChange={(event) => setBranchId(event.target.value)}
                className="mt-1 block h-11 rounded-lg border border-rule-strong bg-shelf-raised px-3 font-normal"
              >
                {place.branches.map((branch) => (
                  <option key={branch.id} value={branch.id}>
                    {branch.name}
                  </option>
                ))}
              </select>
            </label>
          )}
          {branchId && (
            <button
              type="button"
              onClick={() => setReceiving(true)}
              className="inline-flex h-10 items-center gap-2 rounded-lg bg-sign px-4 text-sm font-semibold text-on-sign transition-colors hover:bg-sign-pressed"
            >
              <Wrench className="size-5" aria-hidden />
              Recibir
            </button>
          )}
        </div>
      </div>

      {notice && (
        <p role="status" className="mt-3 rounded-lg bg-stamp-wash px-3 py-2 font-semibold text-paper-stamp">
          {notice}
        </p>
      )}

      {!shown ? (
        <LoaderCircle className="mx-auto mt-16 size-7 animate-spin text-ink-soft" aria-label="Cargando" />
      ) : shown.length === 0 ? (
        <div className="py-12 text-center">
          <p className="font-semibold">Aún no hay órdenes</p>
          <p className="mx-auto mt-1 max-w-sm text-ink-mid">Cuando llegue una moto, un celular o un equipo, tócalo en “Recibir” y anota cómo llega.</p>
        </div>
      ) : (
        <>
          <section aria-label="Órdenes abiertas" className="mt-4">
            <p className="border-y border-rule py-3 font-semibold">
              {open.length === 1 ? "1 orden abierta" : `${open.length} órdenes abiertas`}
              {ready > 0 && <span className="text-paper-stamp"> · {ready === 1 ? "1 lista para entregar" : `${ready} listas para entregar`}</span>}
            </p>
            {open.length === 0 ? <p className="py-6 text-center text-ink-mid">No hay órdenes por atender.</p> : <List rows={open} today={today} onOpen={(id) => void show(id)} />}
          </section>
          {closed.length > 0 && (
            <section aria-label="Órdenes cerradas" className="mt-8">
              <h2 className="font-display text-[15px] font-semibold text-ink">Entregadas y canceladas</h2>
              <List rows={closed} today={today} onOpen={(id) => void show(id)} />
            </section>
          )}
        </>
      )}

      <Sheet open={receiving} title="Recibir" onClose={() => setReceiving(false)}>
        {receiving && branchId && (
          <ReceiveForm
            businessId={businessId}
            branchId={branchId}
            onReceived={(order) => {
              setReceiving(false);
              setRevision((value) => value + 1);
              setOpened(order);
              setNotice(`Orden ${order.code} recibida`);
            }}
          />
        )}
      </Sheet>

      <Sheet open={opened !== null} title={opened ? `Orden ${opened.code}` : "Orden"} onClose={() => setOpened(null)}>
        {opened && branchId && (
          <WorkOrderCard
            key={opened.id}
            businessId={businessId}
            branchId={branchId}
            order={opened}
            tradeName={tradeName}
            people={place.people}
            me={place.me.personId}
            onChanged={(next, message) => {
              setOpened(next);
              setNotice(message);
              setRevision((value) => value + 1);
            }}
          />
        )}
      </Sheet>
    </main>
  );
}

function List({ rows, today, onOpen }: { rows: WorkOrderRow[]; today: string; onOpen: (id: string) => void }) {
  return (
    <ul className="divide-y divide-rule">
      {rows.map((row) => {
        const late = row.promisedOn && row.promisedOn < today && row.status !== "DELIVERED" && row.status !== "CANCELLED";
        return (
          <li key={row.id}>
            <button
              type="button"
              onClick={() => onOpen(row.id)}
              className="grid min-h-16 w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-2 text-left transition-colors hover:bg-shelf sm:px-2"
            >
              <span className="min-w-0">
                <span className="block truncate font-semibold">
                  {row.description}
                  {row.plate ? <span className="font-normal text-ink-soft"> · {row.plate}</span> : null}
                </span>
                <span className="block truncate text-sm text-ink-soft">
                  {row.code} · {row.customerName}
                  {row.promisedOn ? ` · entregar ${formatDate(row.promisedOn)}` : ""}
                </span>
              </span>
              <span className="text-right">
                <span className={`block text-sm ${late ? "font-semibold text-danger" : STATUS_TONE[row.status]}`}>
                  {late ? "Atrasada" : row.pendingCount > 0 ? "Por aprobar" : STATUS_LABELS[row.status]}
                </span>
                {row.approvedCents > 0 && <span className="font-display text-xl leading-none font-semibold tabular">{formatMoney(row.approvedCents)}</span>}
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}
