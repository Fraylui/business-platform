"use client";

import { useState } from "react";
import { Chips, FormProblem, PrimaryButton, TextField } from "@/components/inventory/controls";
import { centsToText, toCents } from "@/domain/inventory";
import { api, errorMessage, newIdempotencyKey, type CustomerDetail, type CustomerInput } from "@/lib/api";

type Kind = NonNullable<CustomerInput["kind"]>;
type DocumentType = NonNullable<CustomerInput["documentType"]>;

interface CustomerFormProps {
  businessId: string;
  customer: CustomerDetail | null;
  /** Only whoever authorizes credit sets a limit or edits a customer. */
  canSetLimit: boolean;
  /** What the person already typed to look for the customer. */
  startName?: string;
  /** Opens as a company when an invoice is being made. */
  startKind?: Kind;
  onSaved: (customerId: string) => void;
}

/** Each part of a name has its own field. A person needs only first names, so the counter never waits. */
export function CustomerForm({ businessId, customer, canSetLimit, startName, startKind, onSaved }: CustomerFormProps) {
  const name = customer?.name;
  const [kind, setKind] = useState<Kind>(customer?.kind ?? startKind ?? "PERSON");
  const [firstNames, setFirstNames] = useState(name?.firstNames ?? startName ?? "");
  const [paternal, setPaternal] = useState(name?.paternalSurname ?? "");
  const [maternal, setMaternal] = useState(name?.maternalSurname ?? "");
  const [legalName, setLegalName] = useState(name?.legalName ?? "");
  const [tradeName, setTradeName] = useState(name?.tradeName ?? "");
  const [phone, setPhone] = useState(customer?.phone ?? "");
  const [documentType, setDocumentType] = useState<DocumentType>(customer?.documentType ?? (kind === "COMPANY" ? "RUC" : "DNI"));
  const [documentNumber, setDocumentNumber] = useState(customer?.documentNumber ?? "");
  const [limit, setLimit] = useState(customer?.creditLimitCents != null ? centsToText(customer.creditLimitCents) : "");
  const [note, setNote] = useState(customer?.note ?? "");
  const [address, setAddress] = useState(customer?.address ?? "");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [key] = useState(newIdempotencyKey);

  const submit = async () => {
    const limitCents = limit.trim() ? toCents(limit) : null;
    if (limit.trim() && limitCents === null) {
      setProblem("Revisa el límite de fiado.");
      return;
    }
    const input: CustomerInput = {
      kind,
      name: kind === "PERSON" ? { firstNames, paternalSurname: paternal, maternalSurname: maternal } : { legalName, tradeName },
      phone: phone || undefined,
      documentType: documentNumber.trim() ? documentType : undefined,
      documentNumber: documentNumber.trim() || undefined,
      note: note || undefined,
      address: address.trim() || undefined,
      creditLimitCents: canSetLimit ? (limitCents ?? undefined) : undefined,
    };
    setBusy(true);
    setProblem(null);
    try {
      if (customer) {
        await api.updateCustomer(businessId, customer.id, customer.version, input);
        onSaved(customer.id);
      } else {
        onSaved((await api.createCustomer(businessId, input, key)).id);
      }
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form
      className="space-y-4 px-5 py-4"
      onSubmit={(event) => {
        event.preventDefault();
        void submit();
      }}
    >
      <Chips
        legend="Es"
        options={[
          { value: "PERSON", label: "Persona" },
          { value: "COMPANY", label: "Empresa" },
        ]}
        value={kind}
        onChange={(next) => {
          setKind(next);
          if (next === "COMPANY") setDocumentType("RUC");
        }}
      />
      {kind === "PERSON" ? (
        <>
          <TextField label="Nombres" value={firstNames} onChange={(event) => setFirstNames(event.target.value)} maxLength={60} autoComplete="off" autoFocus={!customer} />
          <div className="grid gap-3 sm:grid-cols-2">
            <TextField label="Apellido paterno (opcional)" value={paternal} onChange={(event) => setPaternal(event.target.value)} maxLength={40} autoComplete="off" />
            <TextField label="Apellido materno (opcional)" value={maternal} onChange={(event) => setMaternal(event.target.value)} maxLength={40} autoComplete="off" />
          </div>
        </>
      ) : (
        <>
          <TextField label="Razón social" value={legalName} onChange={(event) => setLegalName(event.target.value)} maxLength={120} autoComplete="off" />
          <TextField label="Nombre comercial (opcional)" value={tradeName} onChange={(event) => setTradeName(event.target.value)} maxLength={80} autoComplete="off" />
        </>
      )}
      <TextField
        label="Celular (opcional)"
        hint="Sirve para recordarle su deuda por WhatsApp."
        value={phone}
        onChange={(event) => setPhone(event.target.value.replace(/[^\d ]/g, ""))}
        inputMode="tel"
        maxLength={11}
        autoComplete="off"
      />
      <div className="grid gap-3 sm:grid-cols-[auto_minmax(0,1fr)] sm:items-end">
        <Chips
          legend="Documento (opcional)"
          options={[
            { value: "DNI", label: "DNI" },
            { value: "RUC", label: "RUC" },
            { value: "CE", label: "C. E." },
          ]}
          value={documentType}
          onChange={setDocumentType}
        />
        <TextField label={`Número de ${documentType === "CE" ? "carné" : documentType}`} value={documentNumber} onChange={(event) => setDocumentNumber(event.target.value)} maxLength={12} autoComplete="off" />
      </div>
      {canSetLimit && (
        <TextField
          label="Límite de fiado (S/, opcional)"
          hint="Si lo pasa, solo puede fiar quien tenga permiso y un monto suficiente en su rol."
          value={limit}
          onChange={(event) => setLimit(event.target.value.replace(/[^\d.,]/g, ""))}
          inputMode="decimal"
          autoComplete="off"
        />
      )}
      <TextField label="Dirección" value={address} onChange={(event) => setAddress(event.target.value)} maxLength={200} autoComplete="off" />
      <TextField label="Nota (opcional)" value={note} onChange={(event) => setNote(event.target.value)} maxLength={200} autoComplete="off" />
      <FormProblem message={problem} />
      <PrimaryButton busy={busy} busyLabel="Guardando">
        {customer ? "Guardar cambios" : "Guardar cliente"}
      </PrimaryButton>
    </form>
  );
}
