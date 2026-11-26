"use client";

import { Plus } from "lucide-react";
import { useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { FormProblem } from "@/components/inventory/controls";
import { Sheet } from "@/components/sheet";
import { Empty, Loading, Notice, Page, PageHeader, Toolbar, Unavailable } from "@/components/ui/page";
import { PrintButtons } from "@/components/ui/print-buttons";
import { FilterChips } from "@/components/ui/table";
import { TRANSFER_STATUSES, transferPrintModel, transferStatusLabel } from "@/domain/transfers";
import { api, errorMessage, type Branch, type MyAccess, type Transfer, type TransferRow, type TransferStatus } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { TransferForm } from "./transfer-form";
import { TransferPaper } from "./transfer-paper";
import { TransferReceive } from "./transfer-receive";

const STATUS_TONE: Record<TransferStatus, string> = {
  IN_TRANSIT: "text-notebook",
  RECEIVED: "text-stamp",
  RECEIVED_SHORT: "text-warn",
  CANCELLED: "text-ink-faint",
};

const day = new Intl.DateTimeFormat("es-PE", { dateStyle: "medium", timeStyle: "short", timeZone: "America/Lima" });

export function TransfersScreen() {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {business && <Transfers key={business.id} businessId={business.id} tradeName={business.tradeName} />}
    </div>
  );
}

function Transfers({ businessId, tradeName }: { businessId: string; tradeName: string }) {
  const [place, setPlace] = useState<{ access: MyAccess; branches: Branch[] } | null>(null);
  const [status, setStatus] = useState<TransferStatus | "ALL">("ALL");
  const [rows, setRows] = useState<{ key: string; list: TransferRow[] } | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);
  const [creating, setCreating] = useState(false);
  const [opened, setOpened] = useState<Transfer | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.access(businessId), api.branches(businessId)]).then(
      ([access, branches]) => active && setPlace({ access, branches }),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId]);

  const allowed = place !== null && (place.access.owner || "STOCK_TRANSFER" in place.access.permissions);
  const key = `${status}|${revision}`;
  useEffect(() => {
    if (!allowed) return;
    let active = true;
    api.transfers(businessId).then(
      (list) => active && setRows({ key, list }),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, allowed, key]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 3200);
    return () => window.clearTimeout(id);
  }, [notice]);

  if (failure && !rows) return <Page><FormProblem message={failure} /></Page>;
  if (!place)
    return (
      <Page>
        <Loading />
      </Page>
    );
  if (place.branches.length < 2) {
    return <Unavailable title="Traspasos" detail="Los traspasos sirven cuando tienes dos o más sucursales. Agrégalas en Ajustes, en Sucursales." />;
  }
  if (!allowed) return <Unavailable title="Traspasos" detail="Tu rol no puede enviar ni recibir mercadería entre sucursales." />;

  const mine = (branchId: string) =>
    place.access.owner || place.access.allBranches || place.access.permissions.STOCK_TRANSFER === "ALL" || place.access.branchIds.includes(branchId);
  const shown = rows?.key === key ? rows.list : null;
  const toReceive = shown?.filter((row) => row.status === "IN_TRANSIT" && mine(row.toBranchId)) ?? [];
  const onTheWay = shown?.filter((row) => row.status === "IN_TRANSIT" && !mine(row.toBranchId)) ?? [];
  const history = shown?.filter((row) => (status === "ALL" ? row.status !== "IN_TRANSIT" : row.status === status)) ?? [];

  const open = async (id: string) => {
    try {
      setOpened(await api.transfer(businessId, id));
    } catch (reason) {
      setNotice(errorMessage(reason));
    }
  };

  const changed = (next: Transfer, message: string) => {
    setOpened(next);
    setCreating(false);
    setNotice(message);
    setRevision((value) => value + 1);
  };

  return (
    <Page>
      <PageHeader area="Catálogo" title="Traspasos" lead="Mercadería que pasa de una sucursal a otra, con su costo, sus lotes y sus series.">
        <button
          type="button"
          onClick={() => setCreating(true)}
          className="flex h-11 items-center gap-2 rounded-xl bg-sign px-4 font-semibold text-on-sign"
        >
          <Plus className="size-4" aria-hidden />
          Nuevo traspaso
        </button>
      </PageHeader>

      {!shown ? (
        <Loading shape="list" />
      ) : shown.length === 0 ? (
        <Empty title="Aún no hay traspasos" detail="Cuando envíes mercadería a otra sucursal, aquí verás lo que está en camino y lo que llegó." />
      ) : (
        <div className="mt-4 space-y-8">
          {toReceive.length > 0 && (
            <section aria-label="Por recibir">
              <h2 className="font-display text-base font-semibold">Por recibir</h2>
              <List rows={toReceive} onOpen={(id) => void open(id)} />
            </section>
          )}
          {onTheWay.length > 0 && (
            <section aria-label="En camino">
              <h2 className="font-display text-base font-semibold">En camino</h2>
              <List rows={onTheWay} onOpen={(id) => void open(id)} />
            </section>
          )}
          <section aria-label="Historial">
            <h2 className="font-display text-base font-semibold">Historial</h2>
            <Toolbar className="mt-2">
              <FilterChips
                label="Filtrar por estado"
                value={status}
                onChange={setStatus}
                chips={[{ value: "ALL" as const, label: "Cerrados" }, ...TRANSFER_STATUSES.map((value) => ({ value, label: transferStatusLabel(value) }))]}
              />
            </Toolbar>
            {history.length === 0 ? <p className="py-4 text-ink-mid">Nada por aquí todavía.</p> : <List rows={history} onOpen={(id) => void open(id)} />}
          </section>
        </div>
      )}

      <Notice message={notice} />

      <Sheet open={creating} title="Nuevo traspaso" onClose={() => setCreating(false)}>
        {creating && (
          <TransferForm
            businessId={businessId}
            access={place.access}
            branches={place.branches}
            onSent={(sent) => changed(sent, sent.status === "IN_TRANSIT" ? `${sent.code} va en camino a ${sent.toBranchName}.` : `${sent.code} enviado y recibido.`)}
          />
        )}
      </Sheet>

      <Sheet open={opened !== null} title={opened ? `Traspaso ${opened.code}` : "Traspaso"} onClose={() => setOpened(null)}>
        {opened && (
          <TransferCard
            key={`${opened.id}-${opened.status}`}
            businessId={businessId}
            tradeName={tradeName}
            transfer={opened}
            canReceive={mine(opened.toBranchId)}
            canCancel={mine(opened.fromBranchId)}
            onChanged={changed}
          />
        )}
      </Sheet>
    </Page>
  );
}

function List({ rows, onOpen }: { rows: TransferRow[]; onOpen: (id: string) => void }) {
  return (
    <ul className="mt-2 divide-y divide-rule-soft">
      {rows.map((row) => (
        <li key={row.id}>
          <button
            type="button"
            onClick={() => onOpen(row.id)}
            className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-6 py-3.5 text-left transition-colors hover:bg-shelf sm:-mx-3 sm:px-3"
          >
            <span className="min-w-0">
              <span className="block truncate font-medium">
                {row.fromBranchName} → {row.toBranchName}
              </span>
              <span className="block truncate text-[13px] text-ink-soft">
                <span className="font-mono">{row.code}</span> · {row.lineCount} {row.lineCount === 1 ? "producto" : "productos"} · {day.format(new Date(row.sentAt))}
              </span>
            </span>
            <span className={`text-sm font-semibold ${STATUS_TONE[row.status]}`}>{transferStatusLabel(row.status)}</span>
          </button>
        </li>
      ))}
    </ul>
  );
}

function TransferCard({
  businessId,
  tradeName,
  transfer,
  canReceive,
  canCancel,
  onChanged,
}: {
  businessId: string;
  tradeName: string;
  transfer: Transfer;
  canReceive: boolean;
  canCancel: boolean;
  onChanged: (next: Transfer, message: string) => void;
}) {
  const [cancelling, setCancelling] = useState(false);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const model = transferPrintModel(transfer, tradeName);
  const inTransit = transfer.status === "IN_TRANSIT";

  const cancel = async () => {
    setBusy(true);
    setFailure(null);
    try {
      const next = await api.cancelTransfer(businessId, transfer.id);
      onChanged(next, `${next.code} cancelado: la mercadería volvió a ${next.fromBranchName}.`);
    } catch (reason) {
      setFailure(errorMessage(reason));
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4 p-4 sm:p-5">
      <div className="paper-shadow">
        <TransferPaper model={model} sentAt={transfer.sentAt} status={transferStatusLabel(transfer.status)} />
      </div>
      <PrintButtons targetId="printable-transfer" />

      {inTransit && canReceive && (
        <TransferReceive
          businessId={businessId}
          transfer={transfer}
          onDone={(next) => onChanged(next, next.status === "RECEIVED" ? `${next.code} recibido.` : `${next.code} recibido con diferencia.`)}
        />
      )}

      {inTransit &&
        canCancel &&
        (cancelling ? (
          <span className="flex flex-wrap items-center gap-2">
            <span className="text-sm text-ink-mid">La mercadería vuelve a {transfer.fromBranchName}. ¿Cancelar?</span>
            <button type="button" disabled={busy} onClick={() => void cancel()} className="h-11 rounded-lg bg-danger px-3 font-semibold text-counter disabled:opacity-50">
              Cancelar traspaso
            </button>
            <button type="button" onClick={() => setCancelling(false)} className="h-11 rounded-lg px-3 font-semibold hover:bg-shelf">
              No
            </button>
          </span>
        ) : (
          <button type="button" onClick={() => setCancelling(true)} className="h-11 rounded-lg px-3 font-semibold text-danger hover:bg-shelf">
            Cancelar traspaso
          </button>
        ))}
      <FormProblem message={failure} />

      <div className="hidden print:block">
        <TransferPaper model={model} sentAt={transfer.sentAt} status={null} printable />
      </div>
    </div>
  );
}
