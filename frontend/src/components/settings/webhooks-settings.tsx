"use client";

import { Copy, Send, Trash2 } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { FormProblem, TextField } from "@/components/inventory/controls";
import { Loading } from "@/components/ui/page";
import { api, errorMessage, type WebhookDelivery, type WebhookEndpoint } from "@/lib/api";

const EVENTS: { value: string; label: string }[] = [
  { value: "sale.completed", label: "Venta hecha" },
  { value: "sale.voided", label: "Venta anulada" },
  { value: "return.recorded", label: "Devolución" },
  { value: "cash.closed", label: "Caja cerrada" },
  { value: "stock.low", label: "Stock en su mínimo" },
];
const eventName = (type: string) => EVENTS.find((item) => item.value === type)?.label ?? type;
const STATUS: Record<string, string> = { PENDING: "En cola", SUCCEEDED: "Entregado", FAILED: "Falló, se reintenta", GAVE_UP: "No se pudo entregar" };
const when = new Intl.DateTimeFormat("es-PE", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit", timeZone: "America/Lima" });

/** Other systems that hear about the business's events: accounting, an online shop, a spreadsheet. */
export function WebhooksSettings({ businessId }: { businessId: string }) {
  const [endpoints, setEndpoints] = useState<WebhookEndpoint[] | null>(null);
  const [deliveries, setDeliveries] = useState<WebhookDelivery[]>([]);
  const [url, setUrl] = useState("");
  const [events, setEvents] = useState<string[]>(["sale.completed"]);
  const [secret, setSecret] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    Promise.all([api.webhooks(businessId), api.webhookDeliveries(businessId)]).then(
      ([list, history]) => {
        if (!active) return;
        setEndpoints(list);
        setDeliveries(history);
      },
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, revision]);

  const act = async (work: () => Promise<unknown>) => {
    setBusy(true);
    setProblem(null);
    setMessage(null);
    try {
      await work();
      setRevision((value) => value + 1);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const add = (event: FormEvent) => {
    event.preventDefault();
    void act(async () => {
      const created = await api.createWebhook(businessId, url.trim(), events);
      setSecret(created.secret);
      setUrl("");
    });
  };

  const test = (endpoint: WebhookEndpoint) =>
    void act(async () => {
      const result = await api.testWebhook(businessId, endpoint.id);
      setMessage(
        result.delivered
          ? `La prueba llegó a ${endpoint.url} (respondió ${result.responseCode}).`
          : result.refused
            ? "La dirección no apunta a un sitio público de internet, así que no se envió."
            : `La prueba no llegó${result.responseCode ? `: respondió ${result.responseCode}` : ": no respondió a tiempo"}.`,
      );
    });

  if (endpoints === null) return problem ? <FormProblem message={problem} /> : <Loading shape="block" />;

  return (
    <div className="space-y-5">
      {secret && (
        <div role="status" className="rounded-xl border border-sign bg-sign-wash p-3">
          <p className="font-semibold">Guarda esta clave ahora: no se vuelve a mostrar.</p>
          <p className="mt-1 text-sm text-ink-soft">Con ella, el otro sistema comprueba que el aviso viene de tu negocio (cabecera Darrev-Signature).</p>
          <div className="mt-2 flex items-center gap-2">
            <code className="min-w-0 flex-1 truncate rounded-lg bg-shelf-raised px-2 py-1.5 font-mono text-sm">{secret}</code>
            <button type="button" onClick={() => void navigator.clipboard?.writeText(secret)} aria-label="Copiar la clave" className="grid size-9 place-items-center rounded-lg border border-rule">
              <Copy className="size-4" aria-hidden />
            </button>
          </div>
          <button type="button" onClick={() => setSecret(null)} className="mt-2 h-9 text-sm font-semibold text-notebook">
            Ya la guardé
          </button>
        </div>
      )}

      {endpoints.length > 0 && (
        <ul className="divide-y divide-rule-soft rounded-xl border border-rule">
          {endpoints.map((endpoint) => (
            <li key={endpoint.id} className="flex flex-wrap items-center gap-3 p-3">
              <span className="min-w-0 flex-1">
                <span className="block truncate font-mono text-sm font-semibold">{endpoint.url}</span>
                <span className="block text-sm text-ink-soft">{endpoint.eventTypes.map(eventName).join(", ")}</span>
              </span>
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  role="switch"
                  checked={endpoint.enabled}
                  disabled={busy}
                  onChange={(event) => void act(() => api.enableWebhook(businessId, endpoint.id, event.target.checked))}
                  className="size-5 accent-[var(--sign)]"
                />
                <span className="sr-only">Activa</span>
              </label>
              <button type="button" disabled={busy} onClick={() => test(endpoint)} aria-label={`Enviar una prueba a ${endpoint.url}`} className="grid size-9 place-items-center rounded-lg text-ink-soft hover:text-ink">
                <Send className="size-4" aria-hidden />
              </button>
              <button type="button" disabled={busy} onClick={() => void act(() => api.deleteWebhook(businessId, endpoint.id))} aria-label={`Quitar ${endpoint.url}`} className="grid size-9 place-items-center rounded-lg text-ink-soft hover:text-danger">
                <Trash2 className="size-4" aria-hidden />
              </button>
            </li>
          ))}
        </ul>
      )}
      {message && <p className="text-sm">{message}</p>}

      <form onSubmit={add} className="space-y-3 rounded-xl border border-rule p-3">
        <p className="text-sm font-semibold">Conectar otro sistema</p>
        <TextField label="Dirección (https://…)" value={url} onChange={(event) => setUrl(event.target.value)} inputMode="url" maxLength={500} placeholder="https://tu-sistema.com/avisos" autoComplete="off" />
        <fieldset>
          <legend className="text-sm font-semibold">Qué le avisamos</legend>
          <div className="mt-1.5 flex flex-wrap gap-2">
            {EVENTS.map((option) => {
              const on = events.includes(option.value);
              return (
                <button
                  key={option.value}
                  type="button"
                  aria-pressed={on}
                  onClick={() => setEvents(on ? events.filter((item) => item !== option.value) : [...events, option.value])}
                  className={`h-9 rounded-lg border px-3 text-sm font-semibold ${on ? "border-ink bg-ink text-counter" : "border-rule hover:border-rule-strong"}`}
                >
                  {option.label}
                </button>
              );
            })}
          </div>
        </fieldset>
        <FormProblem message={problem} />
        <button type="submit" disabled={busy || !url.trim() || events.length === 0} className="inline-flex h-11 items-center rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-50">
          {busy ? "Conectando…" : "Conectar"}
        </button>
      </form>

      {deliveries.length > 0 && (
        <details className="group">
          <summary className="inline-flex h-10 cursor-pointer list-none items-center text-sm font-semibold text-notebook">
            <span className="group-open:hidden">Ver los últimos envíos ({deliveries.length})</span>
            <span className="hidden group-open:inline">Ocultar los envíos</span>
          </summary>
          <ul className="divide-y divide-rule-soft text-sm">
            {deliveries.map((item) => (
              <li key={item.id} className="flex items-baseline justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="font-semibold">{eventName(item.eventType)}</span> ·{" "}
                  <span className={item.status === "SUCCEEDED" ? "text-stamp" : item.status === "PENDING" ? "text-ink-soft" : "text-danger"}>{STATUS[item.status] ?? item.status}</span>
                  {item.responseCode ? <span className="text-ink-faint"> ({item.responseCode})</span> : null}
                </span>
                <span className="shrink-0 font-mono text-xs text-ink-faint tabular">{item.lastAttemptAt ? when.format(new Date(item.lastAttemptAt)) : "—"}</span>
              </li>
            ))}
          </ul>
        </details>
      )}
    </div>
  );
}
