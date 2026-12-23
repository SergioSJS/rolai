// Estado das rolagens salvas, espelhado no localStorage.

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  addMacro,
  importMacros,
  isMacrosKey,
  loadMacros,
  moveMacro,
  moveMacroTo,
  removeMacro,
  saveMacros,
  updateMacro,
} from "./macros";
import type { Macro, MacroContent } from "./macros";
import type { MacroLook } from "./macroLook";

export interface MacroStore {
  macros: Macro[];
  /** false = lista cheia (MAX_MACROS), nada foi salvo. */
  add: (name: string, content: MacroContent, look?: MacroLook) => boolean;
  /** false = ela nao existe mais (apagada com a edicao aberta). */
  update: (id: string, name: string, content: MacroContent, look?: MacroLook) => boolean;
  remove: (id: string) => void;
  move: (id: string, delta: -1 | 1) => void;
  moveTo: (id: string, index: number) => void;
  /** Quantas entraram e quantas nao couberam, ou null se o texto nao serve. */
  importText: (text: string) => { added: number; left: number } | null;
}

export function useMacros(): MacroStore {
  const [macros, setMacros] = useState<Macro[]>(() => loadMacros(window.localStorage));

  // Le do storage antes de cada mudanca, e nao do estado: com duas abas
  // abertas, salvar na segunda apagaria o que a primeira acabou de guardar.
  const change = useCallback((fn: (current: Macro[]) => Macro[]) => {
    const next = fn(loadMacros(window.localStorage));
    try {
      saveMacros(window.localStorage, next);
    } catch {
      throw new Error("O navegador não deixou guardar: o armazenamento está cheio ou bloqueado.");
    }
    setMacros(next);
    return next;
  }, []);

  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (isMacrosKey(event.key)) setMacros(loadMacros(window.localStorage));
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, []);

  return useMemo(
    () => ({
      macros,
      add: (name, content, look) => {
        const before = loadMacros(window.localStorage).length;
        return change((c) => addMacro(c, name, content, look)).length > before;
      },
      update: (id, name, content, look) =>
        change((c) => updateMacro(c, id, name, content, look)).some((m) => m.id === id),
      remove: (id) => change((c) => removeMacro(c, id)),
      move: (id, delta) => change((c) => moveMacro(c, id, delta)),
      moveTo: (id, index) => change((c) => moveMacroTo(c, id, index)),
      importText: (text) => {
        const result = importMacros(loadMacros(window.localStorage), text);
        if (result === null) return null;
        change(() => result.macros);
        return { added: result.added, left: result.left };
      },
    }),
    [macros, change],
  );
}
