"use client";

import { BellRing, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { FormProblem } from "@/components/inventory/controls";
import { Loading } from "@/components/ui/page";
import { asRequest, hasTemplate, RULE_TEMPLATES, type RuleTemplate } from "@/domain/automation";
import { centsToText, toCents } from "@/domain/inventory";
import { api, errorMessage, type AutomationRule, type AutomationRun } from "@/lib/api";

const when = new Intl.DateTimeFormat("es-PE", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit", timeZone: "America/Lima" });

/**
 * The owner's rules: ready-made ones turned on in a tap, each read back as one sentence, with an on-off switch and a
 * short history of what they did.
 */
export function AutomationRules({ businessId }: { businessId: string }) {
  const [rules, setRules] = useState<AutomationRule[] | null>(null);
  const [runs, setRuns] = useState<AutomationRun[]>([]);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let active = true;
    Promise.all([api.automationRules(businessId), api.automationRuns(businessId)]).then(
      ([loaded, history]) => {
        if (!active) return;
        setRules(loaded);
        setRuns(history);
      },
      (reason: unknown) => active && setProblem(errorMessage(reason)),
    );
    return () => {
      active = false;
    };
  }, [businessId, revision]);

  const run = async (key: string, work: () => Promise<unknown>) => {
    setBusy(key);
    setProblem(null);
    try {
      await work();
      setRevision((value) => value + 1);
    } catch (reason) {
      setProblem(errorMessage(reason));
    } finally {
      setBusy(null);
    }
  };

  if (rules === null) return problem ? <FormProblem message={problem} /> : <Loading shape="block" />;
  const offered = RULE_TEMPLATES.filter((template) => !hasTemplate(rules, template));

  return (
    <div className="space-y-6">
      {rules.length > 0 && (
        <ul className="divide-y divide-rule-soft rounded-xl border border-rule">
          {rules.map((rule) => (
            <li key={rule.id} className="flex items-start gap-3 p-3">
              <BellRing className={`mt-0.5 size-4 shrink-0 ${rule.enabled ? "text-sign" : "text-ink-faint"}`} aria-hidden />
              <span className="min-w-0 flex-1">
                <span className="block font-semibold">{rule.name}</span>
                <span className="block text-sm text-ink-soft">{rule.summary}</span>
              </span>
              <label className="flex shrink-0 items-center gap-2 text-sm">
                <span className="sr-only">{rule.enabled ? `Apagar ${rule.name}` : `Encender ${rule.name}`}</span>
                <input
                  type="checkbox"
                  role="switch"
                  checked={rule.enabled}
                  disabled={busy !== null}
                  onChange={(event) => void run(rule.id, () => api.updateAutomationRule(businessId, rule.id, rule.version, asRequest(rule, event.target.checked)))}
                  className="size-5 accent-[var(--sign)]"
                />
              </label>
              <button
                type="button"
                aria-label={`Borrar ${rule.name}`}
                disabled={busy !== null}
                onClick={() => void run(rule.id, () => api.deleteAutomationRule(businessId, rule.id))}
                className="grid size-9 shrink-0 place-items-center rounded-lg text-ink-soft hover:text-danger"
              >
                <Trash2 className="size-4" aria-hidden />
              </button>
            </li>
          ))}
        </ul>
      )}

      {offered.length > 0 && (
        <div>
          <p className="text-sm font-semibold">{rules.length === 0 ? "Empieza con una de estas" : "Agregar otra"}</p>
          <div className="mt-2 grid gap-2 sm:grid-cols-2">
            {offered.map((template) => (
              <TemplateCard key={template.key} template={template} busy={busy === template.key} disabled={busy !== null} onAdd={(cents) => void run(template.key, () => api.createAutomationRule(businessId, template.build(cents)))} />
            ))}
          </div>
        </div>
      )}
      <FormProblem message={problem} />

      {runs.length > 0 && (
        <details className="group">
          <summary className="inline-flex h-10 cursor-pointer list-none items-center text-sm font-semibold text-notebook">
            <span className="group-open:hidden">Ver lo que hicieron ({runs.length})</span>
            <span className="hidden group-open:inline">Ocultar lo que hicieron</span>
          </summary>
          <ul className="divide-y divide-rule-soft text-sm">
            {runs.map((item) => (
              <li key={item.id} className="flex items-baseline justify-between gap-3 py-2">
                <span className="min-w-0">
                  <span className="font-semibold">{item.ruleName}</span> · <span className="text-ink-soft">{item.detail}</span>
                </span>
                <span className="shrink-0 font-mono text-xs text-ink-faint tabular">{when.format(new Date(item.ranAt))}</span>
              </li>
            ))}
          </ul>
        </details>
      )}
    </div>
  );
}

function TemplateCard({ template, busy, disabled, onAdd }: { template: RuleTemplate; busy: boolean; disabled: boolean; onAdd: (cents: number) => void }) {
  const [amount, setAmount] = useState(template.amount ? centsToText(template.amount.defaultCents) : "");
  const cents = template.amount ? toCents(amount) : 0;
  return (
    <div className="flex flex-col gap-2 rounded-xl border border-rule p-3">
      <p className="font-semibold">{template.name}</p>
      <p className="text-sm text-ink-soft">{template.detail}</p>
      {template.amount && (
        <label className="flex items-center gap-2 text-sm">
          <span className="text-ink-soft">{template.amount.label} S/</span>
          <input
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
            inputMode="decimal"
            aria-label={`${template.amount.label} (soles)`}
            className="h-9 w-24 rounded-lg border border-rule bg-shelf-raised px-2 text-right font-mono text-base tabular"
          />
        </label>
      )}
      <button
        type="button"
        disabled={disabled || cents === null}
        onClick={() => cents !== null && onAdd(cents)}
        className="mt-auto inline-flex h-10 w-fit items-center rounded-lg bg-ink px-3 text-sm font-semibold text-counter disabled:opacity-50"
      >
        {busy ? "Activando…" : "Activar"}
      </button>
    </div>
  );
}
