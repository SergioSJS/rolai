// De que rolagem saiu cada resultado MEU do historico, pra poder salva-la
// dali (specs/13-rolagens-salvas.md).
//
// O RollResult nao traz os campos do sistema (modificador, CD...), so o que
// saiu deles, e o eco da sala volta sem nada alem do resultado. A chave e o
// `timestamp` que o motor carimba: atravessa a sala intacto.

import { cleanInputs } from "./macros";
import type { MacroContent } from "./macros";
import type { StorageLike } from "./settings";
import type { RollResult } from "@rolai/rules-engine";

const SOURCES_KEY = "rolai.rollSources";
// O historico da sala guarda mais que isso, mas quem salva quer uma recente.
const MAX_SOURCES = 100;

type Entry = [timestamp: string, content: MacroContent];

function load(storage: StorageLike): Entry[] {
  try {
    const parsed: unknown = JSON.parse(storage.getItem(SOURCES_KEY) ?? "[]");
    return Array.isArray(parsed)
      ? (parsed.filter(
          (e) => Array.isArray(e) && typeof e[0] === "string" && typeof e[1]?.kind === "string",
        ) as Entry[])
      : [];
  } catch {
    return [];
  }
}

export function rememberSource(
  storage: StorageLike,
  timestamp: string,
  content: MacroContent,
): void {
  const clean =
    "inputs" in content ? { ...content, inputs: cleanInputs(content.inputs) } : content;
  const next = [...load(storage), [timestamp, clean] as Entry].slice(-MAX_SOURCES);
  try {
    storage.setItem(SOURCES_KEY, JSON.stringify(next));
  } catch {
    // Armazenamento cheio: perde-se so o atalho de salvar pelo historico. A
    // rolagem que chamou isto nao pode cair junto.
  }
}

/** Le uma vez so, pra lista inteira do historico. */
export function loadSources(storage: StorageLike): Map<string, MacroContent> {
  return new Map(load(storage));
}

/** null = nao da pra salvar: rolagem de sistema feita por outra pessoa, ou
 *  forcada, que so existe em cima da anterior. */
export function sourceOf(
  sources: Map<string, MacroContent>,
  result: RollResult,
): MacroContent | null {
  const mine = sources.get(result.timestamp);
  if (mine) return mine;
  return result.profile === undefined ? { kind: "notation", notation: result.notation } : null;
}
