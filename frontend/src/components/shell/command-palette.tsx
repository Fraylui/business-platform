"use client";

import { CornerDownLeft, Search, type LucideIcon } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";

export interface Command {
  id: string;
  label: string;
  group: string;
  keywords?: string;
  icon: LucideIcon;
  run: () => void;
}

const fold = (text: string) => text.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();
const words = (query: string) => fold(query).split(/\s+/).filter(Boolean);

/** Spanish-friendly matching: ignores accents and case, and every typed word must appear somewhere. */
export function matches(command: Pick<Command, "label" | "group" | "keywords">, query: string): boolean {
  const haystack = fold(`${command.label} ${command.group} ${command.keywords ?? ""}`);
  return words(query).every((word) => haystack.includes(word));
}

/** Matches whose name holds what was typed come before matches found only through related words. */
export function rank<T extends Pick<Command, "label" | "group" | "keywords">>(commands: T[], query: string): T[] {
  const typed = words(query);
  const byName = (command: T) => (typed.every((word) => fold(command.label).includes(word)) ? 0 : 1);
  return commands
    .filter((command) => matches(command, query))
    .map((command, index) => ({ command, index, score: byName(command) }))
    .sort((a, b) => a.score - b.score || a.index - b.index)
    .map((entry) => entry.command);
}

/** One box to go anywhere or do anything, opened with Ctrl + K or the search button. */
export function CommandPalette({ open, onClose, commands }: { open: boolean; onClose: () => void; commands: Command[] }) {
  return open ? <Palette onClose={onClose} commands={commands} /> : null;
}

/** Mounted fresh on every opening, so it always starts empty. */
function Palette({ onClose, commands }: { onClose: () => void; commands: Command[] }) {
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const input = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLUListElement>(null);

  const found = useMemo(() => rank(commands, query), [commands, query]);

  useEffect(() => {
    input.current?.focus();
  }, []);

  useEffect(() => {
    list.current?.querySelector(`[data-index="${active}"]`)?.scrollIntoView({ block: "nearest" });
  }, [active]);

  const choose = (command: Command | undefined) => {
    if (!command) return;
    onClose();
    command.run();
  };

  const onKeyDown = (event: React.KeyboardEvent) => {
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setActive((index) => Math.min(index + 1, found.length - 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setActive((index) => Math.max(index - 1, 0));
    } else if (event.key === "Enter") {
      event.preventDefault();
      choose(found[active]);
    } else if (event.key === "Escape") {
      event.preventDefault();
      onClose();
    }
  };

  return (
    <div className="fixed inset-0 z-[60] flex items-start justify-center px-4 pt-[12vh]" role="dialog" aria-modal="true" aria-label="Buscar o ir a">
      <button type="button" aria-label="Cerrar búsqueda" tabIndex={-1} className="palette-scrim absolute inset-0 bg-scrim" onClick={onClose} />
      <div className="palette-panel relative w-full max-w-xl overflow-hidden rounded-2xl bg-shelf-raised shadow-float" onKeyDown={onKeyDown}>
        <div className="flex items-center gap-3 border-b border-rule px-4">
          <Search className="size-5 shrink-0 text-ink-faint" aria-hidden />
          <input
            ref={input}
            value={query}
            onChange={(event) => {
              setQuery(event.target.value);
              setActive(0);
            }}
            placeholder="Buscar una pantalla o una acción…"
            aria-label="Buscar"
            role="combobox"
            aria-expanded="true"
            aria-controls="palette-results"
            aria-activedescendant={found[active] ? `palette-${found[active].id}` : undefined}
            className="h-14 flex-1 bg-transparent text-base outline-none placeholder:text-ink-faint"
          />
          <kbd className="rounded border border-rule px-1.5 font-mono text-[11px] text-ink-faint">Esc</kbd>
        </div>
        <ul ref={list} id="palette-results" role="listbox" aria-label="Resultados" className="max-h-[50vh] overflow-y-auto p-2">
          {found.length === 0 && <li className="px-3 py-8 text-center text-sm text-ink-soft">No encontramos nada con “{query}”.</li>}
          {found.map((command, index) => {
            const header = command.group !== found[index - 1]?.group ? command.group : null;
            const Icon = command.icon;
            const selected = index === active;
            return (
              <li key={command.id} role="presentation">
                {header && <p className="px-3 pt-2 pb-1 text-xs font-medium text-ink-faint">{header}</p>}
                <div
                  id={`palette-${command.id}`}
                  role="option"
                  aria-selected={selected}
                  data-index={index}
                  onMouseMove={() => setActive(index)}
                  onClick={() => choose(command)}
                  className={`flex h-11 cursor-pointer items-center gap-3 rounded-lg px-3 text-sm ${selected ? "bg-well text-ink" : "text-ink-mid"}`}
                >
                  <Icon className="size-4 shrink-0" aria-hidden />
                  <span className="flex-1 truncate">{command.label}</span>
                  {selected && <CornerDownLeft className="size-3.5 text-ink-faint" aria-hidden />}
                </div>
              </li>
            );
          })}
        </ul>
      </div>
    </div>
  );
}
