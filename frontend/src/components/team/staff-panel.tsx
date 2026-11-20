"use client";

import { Copy, UserPlus } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Field, FormError, PhoneField, SubmitButton } from "@/components/access/fields";
import { Sheet } from "@/components/sheet";
import { api, ApiError, errorMessage, type Branch, type Role, type StaffMember } from "@/lib/api";

interface StaffPanelProps {
  businessId: string;
  currentPersonId: string;
  staff: StaffMember[];
  roles: Role[];
  branches: Branch[];
  onChanged: () => Promise<void>;
}

const fullName = (member: StaffMember) => `${member.firstNames} ${member.paternalSurname} ${member.maternalSurname}`;

export function StaffPanel({ businessId, currentPersonId, staff, roles, branches, onChanged }: StaffPanelProps) {
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<StaffMember | null>(null);
  const [delivered, setDelivered] = useState<{ name: string; phone: string; password: string } | null>(null);
  const active = staff.filter((member) => member.status === "active");
  const former = staff.filter((member) => member.status === "revoked");

  return (
    <section aria-label="Personal">
      <div className="flex items-center justify-between gap-3">
        <p className="text-ink-mid">
          {active.length} {active.length === 1 ? "persona trabaja" : "personas trabajan"} aquí
        </p>
        <button
          type="button"
          onClick={() => setAdding(true)}
          className="inline-flex h-10 shrink-0 items-center gap-2 rounded-lg bg-sign px-4 text-sm font-semibold text-on-sign transition-colors hover:bg-sign-pressed"
        >
          <UserPlus className="size-5" aria-hidden />
          Agregar
        </button>
      </div>

      <ul className="mt-3 divide-y divide-rule border-y border-rule">
        {active.map((member) => (
          <li key={member.personId}>
            <button
              type="button"
              onClick={() => setEditing(member)}
              className="grid min-h-18 w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-3 py-3 text-left transition-colors hover:bg-shelf sm:px-2"
            >
              <span className="min-w-0">
                <span className="block font-semibold">
                  {fullName(member)}
                  {member.personId === currentPersonId && <span className="ml-2 text-sm font-normal text-ink-soft">(tú)</span>}
                </span>
                <span className="font-mono text-sm text-ink-soft">{member.phone}</span>
              </span>
              <span className="rounded-md bg-well px-2 py-1 text-[13px] font-medium text-ink-mid">{member.assignments[0]?.roleName}</span>
            </button>
          </li>
        ))}
      </ul>

      {former.length > 0 && (
        <details className="mt-5">
          <summary className="flex h-11 cursor-pointer items-center font-semibold text-ink-soft">
            Ya no trabajan aquí ({former.length})
          </summary>
          <ul className="divide-y divide-rule-soft">
            {former.map((member) => (
              <li key={member.personId} className="py-2.5 text-ink-soft">
                {fullName(member)}
              </li>
            ))}
          </ul>
        </details>
      )}

      <Sheet open={adding} title="Agregar trabajador" onClose={() => setAdding(false)}>
        {adding && (
          <AddStaffForm
            businessId={businessId}
            roles={roles}
            branches={branches}
            onAdded={async (result) => {
              setAdding(false);
              if (result) setDelivered(result);
              await onChanged();
            }}
          />
        )}
      </Sheet>

      <Sheet open={delivered !== null} title="Entrega esta clave" onClose={() => setDelivered(null)}>
        {delivered && <TemporaryPassword {...delivered} onDone={() => setDelivered(null)} />}
      </Sheet>

      <Sheet open={editing !== null} title={editing ? fullName(editing) : "Trabajador"} onClose={() => setEditing(null)}>
        {editing && (
          <EditStaffForm
            key={editing.personId}
            businessId={businessId}
            member={editing}
            roles={roles}
            branches={branches}
            canReset={editing.personId !== currentPersonId && !editing.assignments.some((assignment) => roles.find((role) => role.id === assignment.roleId)?.owner)}
            onReset={(password) => {
              setEditing(null);
              setDelivered({ name: editing.firstNames, phone: editing.phone, password });
            }}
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

function RolePicker({ roles, value, onChange }: { roles: Role[]; value: string; onChange: (roleId: string) => void }) {
  return (
    <fieldset>
      <legend className="text-sm font-semibold">Rol</legend>
      <div className="mt-1 divide-y divide-rule-soft rounded-lg border border-rule">
        {roles.map((role) => (
          <label key={role.id} className="flex min-h-12 cursor-pointer items-center gap-3 px-3 has-checked:bg-shelf-raised has-checked:font-semibold">
            <input type="radio" name="role" className="size-5 accent-[var(--sign)]" checked={value === role.id} onChange={() => onChange(role.id)} />
            {role.name}
          </label>
        ))}
      </div>
    </fieldset>
  );
}

function BranchPicker({ branches, value, onChange }: { branches: Branch[]; value: string[]; onChange: (ids: string[]) => void }) {
  if (branches.length < 2) return null;
  return (
    <fieldset>
      <legend className="text-sm font-semibold">Sucursales</legend>
      <p className="text-sm text-ink-soft">Sin marcar ninguna, trabaja en todas.</p>
      <div className="mt-1 divide-y divide-rule-soft rounded-lg border border-rule">
        {branches.map((branch) => (
          <label key={branch.id} className="flex min-h-12 cursor-pointer items-center gap-3 px-3">
            <input
              type="checkbox"
              className="size-5 accent-[var(--sign)]"
              checked={value.includes(branch.id)}
              onChange={(event) => onChange(event.target.checked ? [...value, branch.id] : value.filter((id) => id !== branch.id))}
            />
            {branch.name}
          </label>
        ))}
      </div>
    </fieldset>
  );
}

function AddStaffForm({
  businessId,
  roles,
  branches,
  onAdded,
}: {
  businessId: string;
  roles: Role[];
  branches: Branch[];
  onAdded: (delivered: { name: string; phone: string; password: string } | null) => Promise<void>;
}) {
  const assignable = roles.filter((role) => !role.owner);
  const [firstNames, setFirstNames] = useState("");
  const [paternalSurname, setPaternalSurname] = useState("");
  const [maternalSurname, setMaternalSurname] = useState("");
  const [phone, setPhone] = useState("");
  const [roleId, setRoleId] = useState(assignable.find((role) => role.templateCode === "CASHIER")?.id ?? assignable[0]?.id ?? "");
  const [branchIds, setBranchIds] = useState<string[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [phoneError, setPhoneError] = useState<string>();
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!firstNames.trim() || !paternalSurname.trim() || !maternalSurname.trim()) {
      setError("Completa los nombres y los dos apellidos.");
      return;
    }
    if (!/^9\d{8}$/.test(phone)) {
      setPhoneError("Escribe un celular de 9 dígitos.");
      return;
    }
    setBusy(true);
    setError(null);
    setPhoneError(undefined);
    try {
      const result = await api.addStaff(businessId, { firstNames, paternalSurname, maternalSurname, phone, roleId, branchIds });
      await onAdded(result.temporaryPassword ? { name: firstNames.trim(), phone, password: result.temporaryPassword } : null);
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "STAFF_ALREADY_ACTIVE") setPhoneError(failure.message);
      else setError(errorMessage(failure));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-4 p-5 [&_input:not([type=radio],[type=checkbox])]:bg-paper" noValidate>
      <Field label="Nombres" value={firstNames} onChange={(event) => setFirstNames(event.target.value)} maxLength={80} autoComplete="off" />
      <Field label="Apellido paterno" value={paternalSurname} onChange={(event) => setPaternalSurname(event.target.value)} maxLength={60} autoComplete="off" />
      <Field label="Apellido materno" value={maternalSurname} onChange={(event) => setMaternalSurname(event.target.value)} maxLength={60} autoComplete="off" />
      <PhoneField value={phone} onChange={setPhone} error={phoneError} />
      <RolePicker roles={assignable} value={roleId} onChange={setRoleId} />
      <BranchPicker branches={branches} value={branchIds} onChange={setBranchIds} />
      <FormError message={error} />
      <SubmitButton busy={busy} busyLabel="Agregando">
        Agregar
      </SubmitButton>
    </form>
  );
}

function TemporaryPassword({ name, phone, password, onDone }: { name: string; phone: string; password: string; onDone: () => void }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    await navigator.clipboard?.writeText(password).then(() => setCopied(true)).catch(() => setCopied(false));
  };

  return (
    <div className="p-5">
      <p className="text-ink-mid">
        {name} ingresa con el celular <strong className="font-mono">{phone}</strong> y esta clave. Solo se muestra una vez.
      </p>
      <div className="paper-shadow mt-4">
        <div className="torn-paper px-4 py-7 text-center">
          <p className="font-mono text-xs text-paper-ink-soft">CLAVE TEMPORAL</p>
          <p className="mt-2 font-mono text-2xl font-semibold tracking-wide break-all">{password}</p>
        </div>
      </div>
      <button type="button" onClick={copy} className="mt-4 flex h-12 w-full items-center justify-center gap-2 rounded-xl border border-rule font-semibold">
        <Copy className="size-4" aria-hidden />
        {copied ? "Copiada" : "Copiar clave"}
      </button>
      <button type="button" onClick={onDone} className="mt-2 h-14 w-full rounded-xl bg-ink font-semibold text-counter">
        Ya la entregué
      </button>
    </div>
  );
}

function EditStaffForm({
  businessId,
  member,
  roles,
  branches,
  canReset,
  onReset,
  onSaved,
}: {
  businessId: string;
  member: StaffMember;
  roles: Role[];
  branches: Branch[];
  canReset: boolean;
  onReset: (temporaryPassword: string) => void;
  onSaved: () => Promise<void>;
}) {
  const [roleId, setRoleId] = useState(member.assignments[0]?.roleId ?? "");
  const [branchIds, setBranchIds] = useState(member.assignments.flatMap((assignment) => (assignment.branchId ? [assignment.branchId] : [])));
  const [confirming, setConfirming] = useState(false);
  const [confirmingReset, setConfirmingReset] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const resetPassword = async () => {
    setBusy(true);
    setError(null);
    try {
      const result = await api.resetStaffPassword(businessId, member.personId);
      onReset(result.temporaryPassword);
    } catch (failure) {
      setError(errorMessage(failure));
      setBusy(false);
      setConfirmingReset(false);
    }
  };

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      await onSaved();
    } catch (failure) {
      setError(errorMessage(failure));
      setBusy(false);
      setConfirming(false);
    }
  };

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        void run(() => api.changeAssignment(businessId, member.personId, roleId, branchIds));
      }}
      className="space-y-4 p-5"
    >
      <RolePicker roles={roles} value={roleId} onChange={setRoleId} />
      <BranchPicker branches={branches} value={branchIds} onChange={setBranchIds} />
      <FormError message={error} />
      <SubmitButton busy={busy} busyLabel="Guardando">
        Guardar
      </SubmitButton>

      {canReset &&
        (confirmingReset ? (
          <div className="rounded-xl bg-warn-wash p-3">
            <p className="font-semibold">¿Generar una clave temporal para {member.firstNames}? Se cerrarán sus sesiones abiertas.</p>
            <div className="mt-2 flex gap-2">
              <button type="button" disabled={busy} onClick={() => void resetPassword()} className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter">
                Sí, generar
              </button>
              <button type="button" onClick={() => setConfirmingReset(false)} className="h-11 rounded-lg px-4 font-semibold">
                Cancelar
              </button>
            </div>
          </div>
        ) : (
          <button type="button" onClick={() => setConfirmingReset(true)} className="block h-11 font-semibold underline underline-offset-4">
            Generar clave temporal
          </button>
        ))}

      {confirming ? (
        <div className="rounded-xl bg-warn-wash p-3">
          <p className="font-semibold">¿Retirar a {member.firstNames}? Perderá el acceso de inmediato. Su historial se conserva.</p>
          <div className="mt-2 flex gap-2">
            <button type="button" disabled={busy} onClick={() => void run(() => api.revokeStaff(businessId, member.personId))} className="h-11 rounded-lg bg-ink px-4 font-semibold text-counter">
              Sí, retirar
            </button>
            <button type="button" onClick={() => setConfirming(false)} className="h-11 rounded-lg px-4 font-semibold">
              Cancelar
            </button>
          </div>
        </div>
      ) : (
        <button type="button" onClick={() => setConfirming(true)} className="h-11 font-semibold text-danger underline underline-offset-4">
          Retirar del equipo
        </button>
      )}
    </form>
  );
}
