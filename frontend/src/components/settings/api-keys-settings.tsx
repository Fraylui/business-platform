"use client";

import { Copy, KeyRound } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { FormProblem, TextField } from "@/components/inventory/controls";
import { Loading } from "@/components/ui/page";
import { api, errorMessage, type ApiKey, type ApiScope } from "@/lib/api";

const SCOPES: { value: ApiScope; label: string; detail: string }[] = [
  { value: "PRODUCTS_READ", label: "Productos", detail: "Nombres, precios y stock. Nunca los costos." },
  { value: "SALES_READ", label: "Ventas", detail: "Sucursales y las ventas de cada día." },
];
const scopeName = (scope: ApiScope) => SCOPES.find((item) => item.value === scope)?.label ?? scope;
const when = new Intl.DateTimeFormat("es-PE", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit", timeZone: "America/Lima" });

/** Keys another system uses to read the business's data, shown once, read-only, and revoked in a tap. */
export function ApiKeysSettings({ businessId }: { businessId: string }) {
  const [keys, setKeys] = useState<ApiKey[] | null>(null);
  const [name, setName] = useState("");
  const [scopes, setScopes] = useState<ApiScope[]>(["SALES_READ"]);
  const [secret, setSecret] = useState<string | null>(null);
  const [confirming, setConfirming] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    api.apiKeys(businessId).then(
      (list) => active && setKeys(list),
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, revision]);

  const act = async (work: () => Promise<unknown>) => {
    setBusy(true);
    setProblem(null);
    try {
      await work();
      setRevision((value) => value + 1);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
      setConfirming(null);
    }
  };

  const create = (event: FormEvent) => {
    event.preventDefault();
    void act(async () => {
      const created = await api.createApiKey(businessId, name.trim(), scopes);
      setSecret(created.secret);
      setName("");
    });
  };

  if (keys === null) return problem ? <FormProblem message={problem} /> : <Loading shape="block" />;

  return (
    <div className="space-y-5">
      {secret && (
        <div role="status" className="rounded-xl border border-sign bg-sign-wash p-3">
          <p className="font-semibold">Copia esta llave ahora: no se vuelve a mostrar.</p>
          <p className="mt-1 text-sm text-ink-soft">Dásela solo al sistema que la va a usar. Funciona como una contraseña de solo lectura.</p>
          <div className="mt-2 flex items-center gap-2">
            <code className="min-w-0 flex-1 truncate rounded-lg bg-shelf-raised px-2 py-1.5 font-mono text-sm">{secret}</code>
            <button type="button" onClick={() => void navigator.clipboard?.writeText(secret)} aria-label="Copiar la llave" className="grid size-9 place-items-center rounded-lg border border-rule">
              <Copy className="size-4" aria-hidden />
            </button>
          </div>
          <button type="button" onClick={() => setSecret(null)} className="mt-2 h-9 text-sm font-semibold text-notebook">
            Ya la copié
          </button>
        </div>
      )}

      {keys.length > 0 && (
        <ul className="divide-y divide-rule-soft rounded-xl border border-rule">
          {keys.map((key) => (
            <li key={key.id} className={`flex flex-wrap items-center gap-3 p-3 ${key.revokedAt ? "opacity-60" : ""}`}>
              <KeyRound className="size-4 shrink-0 text-ink-soft" aria-hidden />
              <span className="min-w-0 flex-1">
                <span className="block font-semibold">{key.name}</span>
                <span className="block text-sm text-ink-soft">
                  <span className="font-mono">dk_{key.prefix}_…</span> · {key.scopes.map(scopeName).join(", ")} ·{" "}
                  {key.revokedAt ? "revocada" : key.lastUsedAt ? `usada ${when.format(new Date(key.lastUsedAt))}` : "sin usar"}
                </span>
              </span>
              {!key.revokedAt &&
                (confirming === key.id ? (
                  <button type="button" disabled={busy} onClick={() => void act(() => api.revokeApiKey(businessId, key.id))} className="h-9 rounded-lg bg-danger/10 px-3 text-sm font-semibold text-danger">
                    Sí, revocar
                  </button>
                ) : (
                  <button type="button" disabled={busy} onClick={() => setConfirming(key.id)} className="h-9 rounded-lg px-3 text-sm font-semibold text-ink-soft hover:text-danger">
                    Revocar
                  </button>
                ))}
            </li>
          ))}
        </ul>
      )}

      <form onSubmit={create} className="space-y-3 rounded-xl border border-rule p-3">
        <p className="text-sm font-semibold">Crear una llave</p>
        <TextField label="Para quién es" value={name} onChange={(event) => setName(event.target.value)} maxLength={60} placeholder="Por ejemplo: Mi contador" autoComplete="off" />
        <fieldset>
          <legend className="text-sm font-semibold">Qué podrá leer</legend>
          <div className="mt-1.5 grid gap-2 sm:grid-cols-2">
            {SCOPES.map((option) => {
              const on = scopes.includes(option.value);
              return (
                <button
                  key={option.value}
                  type="button"
                  aria-pressed={on}
                  onClick={() => setScopes(on ? scopes.filter((item) => item !== option.value) : [...scopes, option.value])}
                  className={`rounded-lg border p-2.5 text-left ${on ? "border-ink bg-shelf-raised" : "border-rule hover:border-rule-strong"}`}
                >
                  <span className="block text-sm font-semibold">{option.label}</span>
                  <span className="block text-xs text-ink-soft">{option.detail}</span>
                </button>
              );
            })}
          </div>
        </fieldset>
        <FormProblem message={problem} />
        <button type="submit" disabled={busy || !name.trim() || scopes.length === 0} className="inline-flex h-11 items-center rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-50">
          {busy ? "Creando…" : "Crear llave"}
        </button>
        <p className="text-xs text-ink-soft">
          Se usa con la cabecera <code className="font-mono">Authorization: Bearer dk_…</code> en <code className="font-mono">/api/public/v1</code>. Solo lee; 120 consultas por minuto.
        </p>
      </form>
    </div>
  );
}
