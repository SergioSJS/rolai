// Nome, icone e cor de uma rolagem salva. Usado ao lado do Rolar (SaveMacro)
// e dentro do historico (HistoryList).
//
// Pode estar dentro do <form> de rolagem, entao nada aqui pode ser submit:
// Enter no nome tem que SALVAR, e nao rolar o dado.

import { useEffect, useId, useRef, useState } from "react";
import { MAX_MACRO_NAME } from "../macros";
import type { Macro } from "../macros";
import type { MacroLook } from "../macroLook";
import { PaletteIcon } from "./Glyphs";
import { MacroBadge, MacroLookPicker } from "./MacroLookPicker";

interface MacroNameFormProps {
  className?: string;
  /** Usado quando o nome fica em branco. */
  suggestedName: string;
  /** Rolagem salva sendo editada; null = criar uma nova. */
  editing: Macro | null;
  focusOnOpen: boolean;
  /** Devolve mensagem de erro, ou null se salvou. `id` = atualizar essa. */
  onSave: (name: string, look: MacroLook, id: string | null) => string | null;
  onSaved: (name: string) => void;
  onCancel: () => void;
}

export function MacroNameForm({
  className = "save-macro",
  suggestedName,
  editing,
  focusOnOpen,
  onSave,
  onSaved,
  onCancel,
}: MacroNameFormProps) {
  const [name, setName] = useState(editing?.name ?? "");
  const [look, setLook] = useState<MacroLook>(() => ({
    ...(editing?.icon !== undefined ? { icon: editing.icon } : {}),
    ...(editing?.color !== undefined ? { color: editing.color } : {}),
  }));
  const [picking, setPicking] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const formRef = useRef<HTMLDivElement>(null);
  const inputId = useId();

  useEffect(() => {
    if (focusOnOpen) inputRef.current?.focus();
    // So na montagem: focar de novo roubaria o cursor de quem ja digita.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Editar comeca la em cima, na lista, com o formulario ja fora da tela no
  // celular. O formulario abre, e cresce com a grade de icones, quase sempre no fim da
  // tela. Sem a pagina acompanhar, o clique parecia nao ter feito nada.
  useEffect(() => {
    formRef.current?.scrollIntoView?.({
      block: "nearest",
      behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth",
    });
  }, [picking]);

  const submit = (id: string | null) => {
    const finalName = name.trim() === "" ? suggestedName : name.trim();
    const problem = onSave(finalName, look, id);
    if (problem === null) onSaved(finalName);
    else setError(problem);
  };

  return (
    <div className={className} ref={formRef}>
      <label htmlFor={inputId}>
        {editing ? `Editando "${editing.name}"` : "Nome da rolagem"}
      </label>
      <div className="save-macro-name">
        <button
          type="button"
          className="save-macro-look"
          aria-label="Ícone e cor"
          title="Ícone e cor"
          aria-expanded={picking}
          onClick={() => setPicking((v) => !v)}
        >
          {look.icon === undefined && look.color === undefined ? (
            <PaletteIcon />
          ) : (
            <MacroBadge look={look} />
          )}
        </button>
        <input
          ref={inputRef}
          id={inputId}
          type="text"
          value={name}
          maxLength={MAX_MACRO_NAME}
          placeholder={suggestedName}
          onChange={(e) => setName(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter") {
              e.preventDefault();
              submit(editing?.id ?? null);
            } else if (e.key === "Escape") {
              e.stopPropagation();
              onCancel();
            }
          }}
        />
      </div>
      {picking && <MacroLookPicker look={look} onChange={setLook} />}
      <div className="save-macro-actions">
        <button type="button" onClick={() => submit(editing?.id ?? null)}>
          {editing ? "Atualizar" : "Salvar"}
        </button>
        {editing && (
          <button type="button" className="button-secondary" onClick={() => submit(null)}>
            Salvar como nova
          </button>
        )}
        <button type="button" className="button-ghost" onClick={onCancel}>
          Cancelar
        </button>
      </div>
      {error !== null && <p className="error">{error}</p>}
    </div>
  );
}
