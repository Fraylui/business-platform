"use client";

import { useState } from "react";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { api, errorMessage, newIdempotencyKey, type SupplierDetail, type SupplierInput } from "@/lib/api";

type Kind = NonNullable<SupplierInput["kind"]>;
type DocumentType = NonNullable<SupplierInput["documentType"]>;

interface SupplierFormProps {
  businessId: string;
  supplier: SupplierDetail | null;
  startName?: string;
  /** Inside another form, where a nested form would submit the outer one. */
  embedded?: boolean;
  onSaved: (supplier: { id: string; displayName: string; creditDays: number | null }) => void;
}

/** Each part of a name has its own field. Most suppliers are companies with a RUC. */
export function SupplierForm({ businessId, supplier, startName, embedded = false, onSaved }: SupplierFormProps) {
  const name = supplier?.name;
  const [kind, setKind] = useState<Kind>(supplier?.kind ?? "COMPANY");
  const [firstNames, setFirstNames] = useState(name?.firstNames ?? "");
  const [paternal, setPaternal] = useState(name?.paternalSurname ?? "");
  const [maternal, setMaternal] = useState(name?.maternalSurname ?? "");
  const [legalName, setLegalName] = useState(name?.legalName ?? startName ?? "");
  const [tradeName, setTradeName] = useState(name?.tradeName ?? "");
  const [phone, setPhone] = useState(supplier?.phone ?? "");
  const [documentType, setDocumentType] = useState<DocumentType>(supplier?.documentType ?? "RUC");
  const [documentNumber, setDocumentNumber] = useState(supplier?.documentNumber ?? "");
  const [creditDays, setCreditDays] = useState(supplier?.creditDays != null ? String(supplier.creditDays) : "");
  const [note, setNote] = useState(supplier?.note ?? "");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);

  const submit = async () => {
    const days = creditDays.trim() ? Number(creditDays) : null;
    if (days !== null && (!Number.isInteger(days) || days < 0 || days > 365)) {
      setProblem("Los días de crédito van de 0 a 365.");
      return;
    }
    const input: SupplierInput = {
      kind,
      name: kind === "PERSON" ? { firstNames, paternalSurname: paternal, maternalSurname: maternal } : { legalName, tradeName },
      phone: phone || undefined,
      documentType: documentNumber.trim() ? documentType : undefined,
      documentNumber: documentNumber.trim() || undefined,
      creditDays: days ?? undefined,
      note: note || undefined,
    };
    setBusy(true);
    setProblem(null);
    try {
      const id = supplier ? supplier.id : (await api.createSupplier(businessId, input, key)).id;
      if (supplier) await api.updateSupplier(businessId, supplier.id, supplier.version, input);
      const shown = kind === "PERSON" ? [firstNames, paternal, maternal].map((part) => part.trim()).filter(Boolean).join(" ") : tradeName.trim() ? `${tradeName.trim()} (${legalName.trim()})` : legalName.trim();
      onSaved({ id, displayName: shown, creditDays: days });
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  const fields = (
    <>
      <Chips
        legend="Es"
        options={[
          { value: "COMPANY", label: "Empresa" },
          { value: "PERSON", label: "Persona" },
        ]}
        value={kind}
        onChange={(next) => {
          setKind(next);
          setDocumentType(next === "COMPANY" ? "RUC" : "DNI");
        }}
      />
      {kind === "COMPANY" ? (
        <>
          <TextField label="Razón social" value={legalName} onChange={(event) => setLegalName(event.target.value)} maxLength={120} autoComplete="off" autoFocus={!supplier} />
          <TextField label="Nombre comercial (opcional)" value={tradeName} onChange={(event) => setTradeName(event.target.value)} maxLength={80} autoComplete="off" />
        </>
      ) : (
        <>
          <TextField label="Nombres" value={firstNames} onChange={(event) => setFirstNames(event.target.value)} maxLength={60} autoComplete="off" />
          <div className="grid gap-3 sm:grid-cols-2">
            <TextField label="Apellido paterno (opcional)" value={paternal} onChange={(event) => setPaternal(event.target.value)} maxLength={40} autoComplete="off" />
            <TextField label="Apellido materno (opcional)" value={maternal} onChange={(event) => setMaternal(event.target.value)} maxLength={40} autoComplete="off" />
          </div>
        </>
      )}
      <div className="grid gap-3 sm:grid-cols-[auto_minmax(0,1fr)] sm:items-end">
        <Chips
          legend="Documento (opcional)"
          options={[
            { value: "RUC", label: "RUC" },
            { value: "DNI", label: "DNI" },
            { value: "CE", label: "C. E." },
          ]}
          value={documentType}
          onChange={setDocumentType}
        />
        <TextField label={`Número de ${documentType === "CE" ? "carné" : documentType}`} value={documentNumber} onChange={(event) => setDocumentNumber(event.target.value)} maxLength={12} autoComplete="off" />
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Celular (opcional)" value={phone} onChange={(event) => setPhone(event.target.value.replace(/[^\d ]/g, ""))} inputMode="tel" maxLength={11} autoComplete="off" />
        <TextField
          label="Días de crédito (opcional)"
          hint="Cuántos días suele dar para pagar."
          value={creditDays}
          onChange={(event) => setCreditDays(event.target.value.replace(/\D/g, ""))}
          inputMode="numeric"
          maxLength={3}
          autoComplete="off"
        />
      </div>
      <TextField label="Nota (opcional)" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} placeholder="Ej.: viene los martes" autoComplete="off" />
      <FormProblem message={problem} />
    </>
  );
  const label = supplier ? "Guardar cambios" : "Guardar proveedor";

  if (embedded) {
    return (
      <div className="space-y-4 px-5 py-4">
        {fields}
        <button
          type="button"
          disabled={busy}
          onClick={() => void submit()}
          className="h-14 w-full rounded-xl bg-ink font-semibold text-counter disabled:opacity-60"
        >
          {busy ? "Guardando" : label}
        </button>
      </div>
    );
  }
  return (
    <form
      className="space-y-4 px-5 py-4"
      onSubmit={(event) => {
        event.preventDefault();
        void submit();
      }}
    >
      {fields}
      <PrimaryButton busy={busy} busyLabel="Guardando">
        {label}
      </PrimaryButton>
    </form>
  );
}
