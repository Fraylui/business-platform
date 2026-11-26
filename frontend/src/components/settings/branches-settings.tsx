"use client";

import { Plus } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { FormProblem, controlClass } from "@/components/inventory/controls";
import { SettingsBlock } from "@/components/ui/settings";
import { api, errorMessage, type Branch } from "@/lib/api";

const MAX_NAME = 60;

/** The business's branches: add one, up to as many as it has contracted, or rename one. Branches are never deleted. */
export function BranchesSettings({ businessId }: { businessId: string }) {
  const [branches, setBranches] = useState<Branch[] | null>(null);
  const [editing, setEditing] = useState<{ id: string | null; name: string } | null>(null);
  const [saving, setSaving] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let active = true;
    api.branches(businessId).then(
      (found) => active && setBranches(found),
      (reason: unknown) => active && setFailure(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, version]);

  const name = editing?.name.trim() ?? "";
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!editing || !name) return;
    setSaving(true);
    setFailure(null);
    try {
      if (editing.id) await api.renameBranch(businessId, editing.id, name);
      else await api.addBranch(businessId, name);
      setEditing(null);
      setVersion((value) => value + 1);
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setSaving(false);
    }
  };

  return (
    <SettingsBlock
      title="Sucursales"
      note="Cada local con su stock, su caja y sus reportes. Para pasar mercadería de uno a otro, usa Traspasos."
    >
      {!branches ? (
        failure ? <FormProblem message={failure} /> : <div className="h-20 animate-pulse rounded-xl bg-shelf" aria-label="Cargando sucursales" />
      ) : (
        <div className="space-y-4">
          <ul className="divide-y divide-rule border-y border-rule">
            {branches.map((branch) => (
              <li key={branch.id} className="flex min-h-12 items-center justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="font-semibold">{branch.name}</span>
                  {branch.main && <span className="ml-2 text-sm text-ink-soft">Principal</span>}
                </span>
                <button
                  type="button"
                  onClick={() => setEditing({ id: branch.id, name: branch.name })}
                  className="h-11 shrink-0 rounded-lg px-3 text-sm font-semibold hover:bg-shelf"
                >
                  Renombrar
                </button>
              </li>
            ))}
          </ul>
          {editing ? (
            <form onSubmit={submit} className="flex flex-wrap items-end gap-2">
              <label className="block min-w-0 flex-1 text-sm font-semibold">
                {editing.id ? "Nuevo nombre" : "Nombre de la sucursal"}
                <input
                  value={editing.name}
                  maxLength={MAX_NAME}
                  autoFocus
                  placeholder="Mercado Central"
                  onChange={(event) => setEditing({ ...editing, name: event.target.value })}
                  className={`${controlClass} mt-1`}
                />
              </label>
              <button type="submit" disabled={saving || !name} className="h-12 rounded-xl bg-ink px-4 font-semibold text-counter disabled:opacity-50">
                {saving ? "Guardando…" : editing.id ? "Guardar" : "Agregar"}
              </button>
              <button type="button" onClick={() => setEditing(null)} className="h-12 rounded-xl px-3 font-semibold hover:bg-shelf">
                Cancelar
              </button>
            </form>
          ) : (
            <button
              type="button"
              onClick={() => {
                setFailure(null);
                setEditing({ id: null, name: "" });
              }}
              className="flex h-12 items-center gap-2 rounded-xl border border-rule-strong px-4 font-semibold hover:border-ink"
            >
              <Plus className="size-4" aria-hidden />
              Nueva sucursal
            </button>
          )}
          {failure && <FormProblem message={failure} />}
        </div>
      )}
    </SettingsBlock>
  );
}
