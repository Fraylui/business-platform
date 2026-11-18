"use client";

import { Lock, Plus } from "lucide-react";
import { useRef, useState, type FormEvent } from "react";
import { Field, FormError, SubmitButton } from "@/components/access/fields";
import { Sheet } from "@/components/sheet";
import { api, errorMessage, newIdempotencyKey, type AccessScope, type LimitKey, type Permission, type Role, type RoleInput } from "@/lib/api";
import { limitFields, permissionGroups, scopeLabels, toDisplayLimit, toStoredLimit } from "./labels";

interface RolesPanelProps {
  businessId: string;
  roles: Role[];
  onChanged: () => Promise<void>;
}

const SCOPES: AccessScope[] = ["ALL", "BRANCH", "OWN"];
const unitSuffix = { percent: "%", money: "S/", units: "und." };

export function RolesPanel({ businessId, roles, onChanged }: RolesPanelProps) {
  const [editing, setEditing] = useState<Role | "new" | null>(null);

  return (
    <section aria-label="Roles">
      <div className="flex items-center justify-between gap-3">
        <p className="text-ink-mid">Define qué puede hacer cada persona.</p>
        <button
          type="button"
          onClick={() => setEditing("new")}
          className="inline-flex h-12 shrink-0 items-center gap-2 rounded-xl border border-rule-strong px-4 font-bold transition-colors hover:bg-shelf"
        >
          <Plus className="size-5" aria-hidden />
          Crear rol
        </button>
      </div>

      <ul className="mt-3 divide-y divide-rule border-y border-rule">
        {roles.map((role) => (
          <li key={role.id}>
            <button
              type="button"
              disabled={role.owner}
              onClick={() => setEditing(role)}
              className="grid min-h-16 w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-3 py-3 text-left transition-colors enabled:hover:bg-shelf sm:px-2"
            >
              <span className="font-display text-2xl leading-none font-extrabold uppercase">{role.name}</span>
              <span className="inline-flex items-center gap-1.5 text-sm text-ink-soft">
                {role.owner ? (
                  <>
                    <Lock className="size-4" aria-hidden />
                    Control total
                  </>
                ) : (
                  `${role.permissions.length} ${role.permissions.length === 1 ? "permiso" : "permisos"}`
                )}
              </span>
            </button>
          </li>
        ))}
      </ul>

      <Sheet open={editing !== null} title={editing === "new" ? "Crear rol" : editing ? editing.name : "Rol"} onClose={() => setEditing(null)}>
        {editing && (
          <RoleForm
            key={editing === "new" ? "new" : editing.id}
            businessId={businessId}
            role={editing === "new" ? null : editing}
            onSaved={async () => {
              setEditing(null);
              await onChanged();
            }}
          />
        )}
      </Sheet>
    </section>
  );
}

function RoleForm({ businessId, role, onSaved }: { businessId: string; role: Role | null; onSaved: () => Promise<void> }) {
  const [name, setName] = useState(role?.name ?? "");
  const [grants, setGrants] = useState<Record<string, AccessScope>>(
    Object.fromEntries((role?.permissions ?? []).map((grant) => [grant.permission, grant.scope])),
  );
  const [limits, setLimits] = useState<Record<string, string>>(
    Object.fromEntries(limitFields.map((field) => [field.key, toDisplayLimit(role?.limits[field.key], field.unit)])),
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const idempotencyKey = useRef(newIdempotencyKey());

  const toggle = (permission: string, enabled: boolean) =>
    setGrants((current) => {
      const next = { ...current };
      if (enabled) next[permission] = "BRANCH";
      else delete next[permission];
      return next;
    });

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      await onSaved();
    } catch (failure) {
      setError(errorMessage(failure));
      setBusy(false);
    }
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!name.trim()) {
      setError("Escribe el nombre del rol.");
      return;
    }
    const storedLimits: Partial<Record<LimitKey, number>> = {};
    for (const field of limitFields) {
      const value = limits[field.key].trim();
      if (!value) continue;
      const stored = toStoredLimit(value, field.unit);
      if (!Number.isFinite(stored) || stored < 0 || (field.unit === "percent" && stored > 100)) {
        setError(`Revisa el valor de "${field.label}".`);
        return;
      }
      storedLimits[field.key] = stored;
    }
    const input: RoleInput = {
      name: name.trim(),
      permissions: Object.entries(grants).map(([permission, scope]) => ({ permission: permission as Permission, scope })),
      limits: storedLimits,
    };
    void run(() => (role ? api.updateRole(businessId, role.id, input) : api.createRole(businessId, input, idempotencyKey.current)));
  };

  return (
    <form onSubmit={submit} className="space-y-5 p-5" noValidate>
      <Field label="Nombre del rol" value={name} onChange={(event) => setName(event.target.value)} maxLength={60} autoComplete="off" />

      {permissionGroups.map((group) => (
        <fieldset key={group.title}>
          <legend className="font-display text-2xl font-extrabold text-ink-mid uppercase">{group.title}</legend>
          <div className="divide-y divide-rule-soft">
            {group.permissions.map((permission) => {
              const scope = grants[permission.key];
              return (
                <div key={permission.key} className="py-1.5">
                  <label className="flex min-h-11 cursor-pointer items-center gap-3 font-medium">
                    <input
                      type="checkbox"
                      className="size-5 shrink-0 accent-[var(--sign)]"
                      checked={scope !== undefined}
                      onChange={(event) => toggle(permission.key, event.target.checked)}
                    />
                    {permission.label}
                  </label>
                  {scope && (
                    <div className="mt-1 ml-8 grid grid-cols-3 gap-1 rounded-lg bg-well p-1" role="radiogroup" aria-label={`Alcance: ${permission.label}`}>
                      {SCOPES.map((option) => (
                        <button
                          key={option}
                          type="button"
                          role="radio"
                          aria-checked={scope === option}
                          onClick={() => setGrants((current) => ({ ...current, [permission.key]: option }))}
                          className={`min-h-11 rounded-md px-1 text-sm font-semibold transition-colors ${
                            scope === option ? "bg-shelf-raised text-ink shadow-lift" : "text-ink-soft"
                          }`}
                        >
                          {scopeLabels[option]}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </fieldset>
      ))}

      <fieldset>
        <legend className="font-display text-2xl font-extrabold text-ink-mid uppercase">Límites sin autorización</legend>
        <p className="text-sm text-ink-soft">Si lo dejas vacío, necesitará la aprobación de alguien más.</p>
        <div className="mt-2 grid gap-3 sm:grid-cols-2">
          {limitFields.map((field) => (
            <Field
              key={field.key}
              label={`${field.label} (${unitSuffix[field.unit]})`}
              value={limits[field.key]}
              onChange={(event) => setLimits((current) => ({ ...current, [field.key]: event.target.value.replace(/[^\d.,]/g, "") }))}
              inputMode="decimal"
              autoComplete="off"
            />
          ))}
        </div>
      </fieldset>

      <FormError message={error} />
      <SubmitButton busy={busy} busyLabel="Guardando">
        Guardar rol
      </SubmitButton>
      {role && !role.templateCode && (
        <button
          type="button"
          disabled={busy}
          onClick={() => void run(() => api.deleteRole(businessId, role.id))}
          className="h-11 font-semibold text-danger underline underline-offset-4"
        >
          Eliminar rol
        </button>
      )}
    </form>
  );
}
