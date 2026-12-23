// Rolagens salvas ("macros") — specs/13-rolagens-salvas.md.
//
// Uma macro e a DESCRICAO de uma rolagem, nunca o resultado nem uma conta:
// quem rola continua sendo o rules-engine, pelos mesmos caminhos dos botoes
// de sempre (roll.ts). Por isso cabem aqui os tres formatos que o RollPanel
// ja sabe rolar, e nenhum a mais.
//
// O formato exportado e o MESMO do app Android (Macros.kt): e o que permite
// copiar as rolagens de um lado e colar no outro sem conta nem servidor.

import type { SystemProfile } from "@rolai/rules-engine";
import { familyFor } from "./profileFamilies";
import { coerceInputs, rollFromNotation } from "./roll";
import { cleanLook } from "./macroLook";
import type { MacroLook } from "./macroLook";
import type { StorageLike } from "./settings";

export type MacroContent =
  /** Notacao livre: "1d20+5". */
  | { kind: "notation"; notation: string }
  /** Sistema com dado proprio (pbta, ironsworn...) e os campos preenchidos. */
  | { kind: "profile"; system: string; inputs: Record<string, string> }
  /** Sistema sem dado proprio (roll_under): notacao + campos. */
  | { kind: "overlay"; system: string; notation: string; inputs: Record<string, string> };

export type Macro = { id: string; name: string } & MacroLook & MacroContent;

export const MAX_MACROS = 60;
export const MAX_MACRO_NAME = 32;
// Mesma ordem de grandeza do que o compositor produz; so barra lixo colado.
const MAX_NOTATION = 200;

const MACROS_KEY = "rolai.macros";
const FORMAT_VERSION = 1;

function newId(): string {
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
}

function cleanName(name: string): string {
  return name.trim().replace(/\s+/g, " ").slice(0, MAX_MACRO_NAME).trim();
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

// Campos "push_*" sao escrituracao do Forçar: descrevem a rolagem ANTERIOR.
// Guardados numa macro, fariam aparecer dano travado de uma rolagem que nem
// existiu.
export function cleanInputs(value: unknown): Record<string, string> {
  if (!isRecord(value)) return {};
  const inputs: Record<string, string> = {};
  for (const [id, raw] of Object.entries(value)) {
    if (id.startsWith("push_")) continue;
    // O Android grava numero como numero; a web trabalha com texto de campo.
    if (typeof raw === "string" || typeof raw === "number") inputs[id] = String(raw);
  }
  return inputs;
}

// Valida UM item vindo de fora (storage ou texto colado). null = descarta.
function parseMacro(value: unknown): Macro | null {
  if (!isRecord(value)) return null;
  const name = typeof value["name"] === "string" ? cleanName(value["name"]) : "";
  if (name === "") return null;
  const id = typeof value["id"] === "string" && value["id"] !== "" ? value["id"] : newId();
  const base = { id, name, ...cleanLook(value) };
  const system = typeof value["system"] === "string" ? value["system"] : "";
  const notation =
    typeof value["notation"] === "string" ? value["notation"].trim().slice(0, MAX_NOTATION) : "";

  switch (value["kind"]) {
    case "notation":
      return notation === "" ? null : { ...base, kind: "notation", notation };
    case "profile":
      return system === ""
        ? null
        : { ...base, kind: "profile", system, inputs: cleanInputs(value["inputs"]) };
    case "overlay":
      return system === "" || notation === ""
        ? null
        : { ...base, kind: "overlay", system, notation, inputs: cleanInputs(value["inputs"]) };
    default:
      return null;
  }
}

function parseList(raw: string): Macro[] | null {
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return null;
  }
  const list = isRecord(parsed) ? parsed["macros"] : null;
  if (!Array.isArray(list)) return null;
  const seen = new Set<string>();
  const macros: Macro[] = [];
  for (const item of list) {
    const macro = parseMacro(item);
    if (macro === null) continue;
    // Id repetido faria apagar uma apagar as duas.
    if (seen.has(macro.id)) macro.id = newId();
    seen.add(macro.id);
    macros.push(macro);
  }
  return macros.slice(0, MAX_MACROS);
}

export function loadMacros(storage: StorageLike): Macro[] {
  const raw = storage.getItem(MACROS_KEY);
  return raw === null ? [] : (parseList(raw) ?? []);
}

export function saveMacros(storage: StorageLike, macros: Macro[]): void {
  storage.setItem(MACROS_KEY, JSON.stringify({ v: FORMAT_VERSION, macros }));
}

export function isMacrosKey(key: string | null): boolean {
  return key === MACROS_KEY;
}

// ---------- operacoes ----------

export function addMacro(
  macros: Macro[],
  name: string,
  content: MacroContent,
  look: MacroLook = {},
): Macro[] {
  if (macros.length >= MAX_MACROS) return macros;
  const inputs = "inputs" in content ? { inputs: cleanInputs(content.inputs) } : {};
  return [
    ...macros,
    { id: newId(), name: cleanName(name), ...cleanLook(look), ...content, ...inputs } as Macro,
  ];
}

/** Troca nome, icone, cor e conteudo mantendo a posicao na lista. */
export function updateMacro(
  macros: Macro[],
  id: string,
  name: string,
  content: MacroContent,
  look: MacroLook = {},
): Macro[] {
  const inputs = "inputs" in content ? { inputs: cleanInputs(content.inputs) } : {};
  return macros.map((m) =>
    m.id === id ? ({ id, name: cleanName(name), ...cleanLook(look), ...content, ...inputs } as Macro) : m,
  );
}

export function removeMacro(macros: Macro[], id: string): Macro[] {
  return macros.filter((m) => m.id !== id);
}

/** Sobe (-1) ou desce (+1) uma posicao; nas pontas nao faz nada. */
export function moveMacro(macros: Macro[], id: string, delta: -1 | 1): Macro[] {
  return moveMacroTo(macros, id, macros.findIndex((m) => m.id === id) + delta);
}

/** Leva pra uma posicao (arrastar). Fora da lista, nao faz nada. */
export function moveMacroTo(macros: Macro[], id: string, to: number): Macro[] {
  const from = macros.findIndex((m) => m.id === id);
  if (from === -1 || to === from || to < 0 || to >= macros.length) return macros;
  const next = [...macros];
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved!);
  return next;
}

// ---------- levar pra outro aparelho ----------

export function exportMacros(macros: Macro[]): string {
  // Sem id: ele so vale dentro do aparelho que criou.
  const list = macros.map(({ id: _id, ...rest }) => rest);
  return JSON.stringify({ rolai: "macros", v: FORMAT_VERSION, macros: list });
}

// Icone e cor ficam de fora: colar a mesma rolagem repintada nao e outra.
function contentKey(macro: Macro): string {
  const inputs =
    "inputs" in macro
      ? Object.entries(macro.inputs)
          .filter(([, v]) => v !== "")
          .sort(([a], [b]) => a.localeCompare(b))
      : [];
  return JSON.stringify([
    macro.name.toLowerCase(),
    macro.kind,
    "system" in macro ? macro.system : "",
    "notation" in macro ? macro.notation : "",
    inputs,
  ]);
}

export interface ImportResult {
  macros: Macro[];
  added: number;
  /** Novas que nao couberam (MAX_MACROS). */
  left: number;
}

/** Soma as rolagens coladas as atuais, pulando as identicas. null = o texto
 *  nao e uma lista de rolagens do Rolai. */
export function importMacros(current: Macro[], text: string): ImportResult | null {
  const incoming = parseList(text.trim());
  if (incoming === null || incoming.length === 0) return null;
  const known = new Set(current.map(contentKey));
  const macros = [...current];
  let left = 0;
  for (const macro of incoming) {
    const key = contentKey(macro);
    if (known.has(key)) continue;
    known.add(key);
    if (macros.length >= MAX_MACROS) left += 1;
    else macros.push({ ...macro, id: newId() });
  }
  return { macros, added: macros.length - current.length, left };
}

// ---------- apresentacao ----------

/** "Ironsworn — Ação" -> "Ironsworn". Numa familia, o modo e o que
 *  diferencia: "YZ Alien", "Infaernum Sim ou Não". */
function shortSystemLabel(profile: SystemProfile): string {
  const family = familyFor(profile.system);
  const member = family?.members.find((m) => m.system === profile.system);
  if (family && member) return `${family.shortLabel ?? family.label} ${member.subLabel}`;
  return profile.label.split(" — ")[0]!.trim();
}

/**
 * Os campos prontos pra rolar. O que falta entra com o padrao do sistema,
 * menos o OPCIONAL: ali vazio e resposta ("sem dificuldade, so contar"), e o
 * Android nao grava campo vazio.
 */
export function macroInputs(
  profile: SystemProfile,
  saved: Record<string, string>,
): Record<string, string> {
  const inputs: Record<string, string> = {};
  for (const input of profile.inputs) {
    inputs[input.id] = input.options?.[0]?.value ?? (input.required ? (input.default ?? "") : "");
  }
  return { ...inputs, ...saved };
}

/** So o que se rola, sem nome nem aparencia. */
export function contentOf(macro: Macro): MacroContent {
  if (macro.kind === "notation") return { kind: "notation", notation: macro.notation };
  if (macro.kind === "profile") {
    return { kind: "profile", system: macro.system, inputs: macro.inputs };
  }
  return {
    kind: "overlay",
    system: macro.system,
    notation: macro.notation,
    inputs: macro.inputs,
  };
}

/** Nome usado quando a pessoa salva sem digitar nenhum. */
export function suggestName(content: MacroContent, profile?: SystemProfile): string {
  if (content.kind === "notation") return cleanName(content.notation);
  return cleanName(profile ? shortSystemLabel(profile) : content.system);
}

/** Segunda linha do botao: o que essa rolagem faz. */
export function describeMacro(macro: Macro, profile?: SystemProfile): string {
  if (macro.kind === "notation") return macro.notation;
  if (!profile) return "sistema indisponível";
  const filled = profile.inputs.flatMap((input) => {
    const value = macro.inputs[input.id] ?? "";
    // So zero e vazio somem. "Igual ao padrao" nao basta: Base 1 num pool e
    // o padrao e e tambem o dado que vai rolar.
    if (value === "" || value === "0") return [];
    if (input.options) {
      // Primeira opcao e o "normal" do sistema: citar so polui.
      const index = input.options.findIndex((o) => o.value === value);
      return index > 0 ? [input.options[index]!.label] : [];
    }
    return [`${input.label} ${value}`];
  });
  const head = macro.kind === "overlay" ? macro.notation : shortSystemLabel(profile);
  return [head, ...filled].join(", ");
}

/** Lanca com mensagem amigavel se a rolagem nao funcionaria. Rolar em seco
 *  custa nada e e a unica checagem que nao diverge do motor. */
export function assertRollable(content: MacroContent, profile?: SystemProfile): void {
  if (content.kind !== "profile") {
    // Ler de volta corta em MAX_NOTATION: guardar mais que isso mudaria a
    // rolagem calado.
    if (content.notation.length > MAX_NOTATION) {
      throw new Error(`Rolagem longa demais pra salvar (máximo de ${MAX_NOTATION} caracteres).`);
    }
    rollFromNotation(content.notation);
  }
  if (content.kind !== "notation") {
    if (!profile) throw new Error("sistema indisponível");
    coerceInputs(profile, content.inputs);
  }
}
