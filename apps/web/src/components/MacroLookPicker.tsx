// Icone e cor da rolagem salva: o selo mostrado na lista e a grade de escolha.

import type { CSSProperties } from "react";
import { MACRO_COLORS, MACRO_ICONS, resolveLook } from "../macroLook";
import type { MacroLook } from "../macroLook";

const colorVar = (hex: string) => ({ "--macro-color": hex }) as CSSProperties;

/** Selo da rolagem. Sem icone nem cor escolhidos, nao ocupa espaco. */
export function MacroBadge({ look }: { look: MacroLook }) {
  const resolved = resolveLook(look);
  if (resolved === null) return null;
  return (
    <span className="macro-badge" style={colorVar(resolved.hex)} aria-hidden>
      <svg viewBox="0 0 24 24" fill="currentColor">
        <path d={resolved.path} />
      </svg>
    </span>
  );
}

export function MacroLookPicker({
  look,
  onChange,
}: {
  look: MacroLook;
  onChange: (look: MacroLook) => void;
}) {
  const hex = resolveLook(look)?.hex ?? MACRO_COLORS[0].hex;
  // Tocar no que ja esta escolhido desmarca: e o caminho de volta pro "sem
  // icone", sem precisar de um botao a mais.
  const toggle = (key: keyof MacroLook, id: string) => {
    const next = { ...look };
    if (next[key] === id) delete next[key];
    else next[key] = id;
    onChange(next);
  };
  return (
    <div className="macro-look" style={colorVar(hex)}>
      <div className="macro-look-row" role="group" aria-label="Ícone">
        {MACRO_ICONS.map((icon) => (
          <button
            key={icon.id}
            type="button"
            className="macro-look-icon"
            aria-label={icon.label}
            title={icon.label}
            aria-pressed={look.icon === icon.id}
            onClick={() => toggle("icon", icon.id)}
          >
            <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden>
              <path d={icon.path} />
            </svg>
          </button>
        ))}
      </div>
      <div className="macro-look-row" role="group" aria-label="Cor">
        {MACRO_COLORS.map((color) => (
          <button
            key={color.id}
            type="button"
            className="macro-look-color"
            style={colorVar(color.hex)}
            aria-label={color.label}
            title={color.label}
            aria-pressed={look.color === color.id}
            onClick={() => toggle("color", color.id)}
          />
        ))}
      </div>
    </div>
  );
}
