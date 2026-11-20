"use client";

import { LoaderCircle } from "lucide-react";
import { useCallback, useEffect, useState } from "react";
import { AccessBar } from "@/components/access/session-gate";
import { api, ApiError, errorMessage, type Branch, type Me, type Role, type StaffMember } from "@/lib/api";
import { useActiveBusiness } from "@/state/active-business";
import { RolesPanel } from "./roles-panel";
import { StaffPanel } from "./staff-panel";

type Tab = "staff" | "roles";

interface TeamData {
  staff: StaffMember[];
  roles: Role[];
  branches: Branch[];
}

async function fetchTeam(businessId: string): Promise<TeamData> {
  const [staff, roles, branches] = await Promise.all([api.staff(businessId), api.roles(businessId), api.branches(businessId)]);
  return { staff, roles, branches };
}

export function TeamScreen({ me }: { me: Me }) {
  const { business } = useActiveBusiness();
  return (
    <div className="min-h-dvh">
      <AccessBar />
      {/* A new key discards what was loaded for the previous business. */}
      <TeamWorkspace key={business?.id} businessId={business?.id} currentPersonId={me.person.id} />
    </div>
  );
}

function TeamWorkspace({ businessId, currentPersonId }: { businessId?: string; currentPersonId: string }) {
  const [tab, setTab] = useState<Tab>("staff");
  const [data, setData] = useState<TeamData | null>(null);
  const [denied, setDenied] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const show = useCallback((team: TeamData) => {
    setData(team);
    setError(null);
  }, []);

  const fail = useCallback((failure: unknown) => {
    if (failure instanceof ApiError && failure.status === 403) setDenied(true);
    else setError(errorMessage(failure));
  }, []);

  const load = useCallback(async () => {
    if (businessId) await fetchTeam(businessId).then(show, fail);
  }, [businessId, show, fail]);

  useEffect(() => {
    if (businessId) void fetchTeam(businessId).then(show, fail);
  }, [businessId, show, fail]);

  return (
    <main className="mx-auto w-full max-w-5xl px-4 py-6 sm:px-10 sm:py-10">
      <div>
          <p className="font-mono text-[11px] tracking-[0.12em] text-ink-faint uppercase">Personas</p>
          <h1 className="mt-1 font-display text-[1.75rem] leading-tight font-semibold sm:text-[2rem]">Tu equipo</h1>
        </div>

      {denied && <p className="mt-4 rounded-xl bg-warn-wash p-4 font-semibold">Solo quien gestiona el equipo puede ver esta sección.</p>}
      {error && (
        <div className="mt-4 rounded-xl bg-danger/10 p-4">
          <p className="font-semibold text-danger">{error}</p>
          <button type="button" onClick={() => void load()} className="mt-2 h-11 font-semibold underline underline-offset-4">
            Reintentar
          </button>
        </div>
      )}
      {!data && !denied && !error && <LoaderCircle className="mt-8 size-7 animate-spin text-ink-soft" aria-label="Cargando" />}

      {data && businessId && (
        <>
          <div role="tablist" aria-label="Secciones del equipo" className="mt-4 mb-4 flex gap-1 border-b border-rule">
            {(["staff", "roles"] as const).map((option) => (
              <button
                key={option}
                type="button"
                role="tab"
                aria-selected={tab === option}
                onClick={() => setTab(option)}
                className={`-mb-px h-12 border-b-[3px] px-3 font-semibold transition-colors ${
                  tab === option ? "border-sign text-ink" : "border-transparent text-ink-soft hover:text-ink"
                }`}
              >
                {option === "staff" ? "Personal" : "Roles"}
              </button>
            ))}
          </div>
          {tab === "staff" ? (
            <StaffPanel
              businessId={businessId}
              currentPersonId={currentPersonId}
              staff={data.staff}
              roles={data.roles}
              branches={data.branches}
              onChanged={load}
            />
          ) : (
            <RolesPanel businessId={businessId} roles={data.roles} onChanged={load} />
          )}
        </>
      )}
    </main>
  );
}
