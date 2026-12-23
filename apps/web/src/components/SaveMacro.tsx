// "Salvar" ao lado do Rolar: guarda o que esta montado AGORA como rolagem
// salva (specs/13-rolagens-salvas.md). Fechado e um botao so; aberto, o
// formulario de nome logo abaixo.

import { useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import type { Macro } from "../macros";
import type { MacroLook } from "../macroLook";
import { BookmarkIcon } from "./Glyphs";
import { MacroNameForm } from "./MacroNameForm";

interface SaveMacroProps {
  /** Rotulo acessivel do botao — ha dois na tela quando ha sistema ativo. */
  label: string;
  suggestedName: string;
  /** Rolagem salva aberta pra edicao, se for deste formulario. */
  editing: Macro | null;
  disabled: boolean;
  onSave: (name: string, look: MacroLook, id: string | null) => string | null;
  onCancelEdit: () => void;
  /** Botao Rolar: fica na mesma linha do marcador. */
  children: ReactNode;
}

export function SaveMacro({
  label,
  suggestedName,
  editing,
  disabled,
  onSave,
  onCancelEdit,
  children,
}: SaveMacroProps) {
  const [open, setOpen] = useState(editing !== null);
  const [saved, setSaved] = useState<string | null>(null);

  useEffect(() => {
    if (saved === null) return;
    const timer = setTimeout(() => setSaved(null), 3000);
    return () => clearTimeout(timer);
  }, [saved]);

  // A edicao acabou por fora (outra rolagem tomou o formulario): sem fechar,
  // o que sobra e um "salvar" com o nome da rolagem errada.
  const wasEditing = useRef(editing !== null);
  useEffect(() => {
    if (wasEditing.current && editing === null) setOpen(false);
    wasEditing.current = editing !== null;
  }, [editing]);

  const close = () => {
    setOpen(false);
    if (editing) onCancelEdit();
  };

  return (
    <>
      <div className="roll-row">
        {children}
        <button
          type="button"
          className="save-macro-toggle"
          aria-label={label}
          aria-expanded={open}
          title={label}
          disabled={disabled && !open}
          onClick={() => {
            if (open) {
              close();
              return;
            }
            setSaved(null);
            setOpen(true);
          }}
        >
          <BookmarkIcon />
        </button>
      </div>
      {open && (
        <MacroNameForm
          suggestedName={suggestedName}
          editing={editing}
          // Numa edicao a pessoa veio mexer nos dados, e focar o nome
          // abriria o teclado do celular por cima deles.
          focusOnOpen={editing === null}
          onSave={onSave}
          onSaved={(name) => {
            close();
            setSaved(name);
          }}
          onCancel={close}
        />
      )}
      {saved !== null && (
        <p className="save-macro-done" role="status">
          "{saved}" salva.
        </p>
      )}
    </>
  );
}
