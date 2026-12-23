// Icone e cor de uma rolagem salva: conjuntos FECHADOS, guardados por id.
// O Android tem os mesmos ids (MacroLook.kt) e recebe os desenhos daqui, por
// `npm run build:icons` — mudou o JSON, roda de novo.

import icons from "./macroIcons.json";

export interface MacroLook {
  icon?: string;
  color?: string;
}

export const MACRO_ICONS: readonly { id: string; label: string; path: string }[] = icons;

export const MACRO_COLORS = [
  { id: "verde", label: "Verde", hex: "#25c48f" },
  { id: "vermelho", label: "Vermelho", hex: "#e5484d" },
  { id: "laranja", label: "Laranja", hex: "#e8833a" },
  { id: "dourado", label: "Dourado", hex: "#d9a441" },
  { id: "ciano", label: "Ciano", hex: "#2bb5c4" },
  { id: "azul", label: "Azul", hex: "#4a90e2" },
  { id: "roxo", label: "Roxo", hex: "#9a6cf0" },
  { id: "rosa", label: "Rosa", hex: "#dd5fa8" },
] as const;

/** So o que existe nas listas acima; o resto (texto colado, versao futura)
 *  cai fora sem derrubar a rolagem. */
export function cleanLook(raw: { icon?: unknown; color?: unknown }): MacroLook {
  const look: MacroLook = {};
  const icon = MACRO_ICONS.find((i) => i.id === raw.icon)?.id;
  const color = MACRO_COLORS.find((c) => c.id === raw.color)?.id;
  if (icon !== undefined) look.icon = icon;
  if (color !== undefined) look.color = color;
  return look;
}

/** Desenho e cor prontos, ou null se a pessoa nao escolheu nada. Escolher so
 *  um dos dois basta: o outro cai no padrao. */
export function resolveLook(look: MacroLook): { path: string; hex: string } | null {
  if (look.icon === undefined && look.color === undefined) return null;
  const icon = MACRO_ICONS.find((i) => i.id === look.icon) ?? MACRO_ICONS[0]!;
  const color = MACRO_COLORS.find((c) => c.id === look.color) ?? MACRO_COLORS[0];
  return { path: icon.path, hex: color.hex };
}
