// Rolagens salvas (specs/13-rolagens-salvas.md): um toque rola. Tudo que nao
// e rolar — editar, reordenar, apagar, levar pra outro aparelho — mora atras
// de "Organizar", pra lista do meio do jogo so ter alvo grande.

import { useEffect, useState } from "react";
import type { SystemProfile } from "@rolai/rules-engine";
import { copyText } from "../clipboard";
import { describeMacro, exportMacros, MAX_MACROS } from "../macros";
import type { Macro } from "../macros";
import type { MacroStore } from "../useMacros";
import { useDragReorder } from "../useDragReorder";
import { ArrowDownIcon, ArrowUpIcon, CopyIcon, GripIcon, PencilIcon, TrashIcon } from "./Glyphs";
import { MacroBadge } from "./MacroLookPicker";

// Mesma janela do "Limpar histórico" (ver HistoryActions).
const CONFIRM_TIMEOUT_MS = 8000;

interface MacroBarProps {
  store: MacroStore;
  profileFor: (system: string) => SystemProfile | undefined;
  onRun: (macro: Macro) => void;
  onEdit: (macro: Macro) => void;
  disabled: boolean;
  error: string | null;
}

export function MacroBar({
  store,
  profileFor,
  onRun,
  onEdit,
  disabled,
  error,
}: MacroBarProps) {
  const { macros } = store;
  const [organizing, setOrganizing] = useState(false);
  const [confirming, setConfirming] = useState<string | null>(null);
  const drag = useDragReorder(store.moveTo);

  useEffect(() => {
    if (confirming === null) return;
    const timer = setTimeout(() => setConfirming(null), CONFIRM_TIMEOUT_MS);
    return () => clearTimeout(timer);
  }, [confirming]);

  const profileOf = (macro: Macro) =>
    macro.kind === "notation" ? undefined : profileFor(macro.system);

  return (
    <section className="panel macro-bar" aria-label="Rolagens salvas">
      <div className="macro-header">
        <h2>Rolagens salvas</h2>
        <button
          type="button"
          className="button-ghost macro-organize"
          aria-expanded={organizing}
          onClick={() => {
            setOrganizing((v) => !v);
            setConfirming(null);
          }}
        >
          {organizing ? "Pronto" : macros.length === 0 ? "Importar" : "Organizar"}
        </button>
      </div>

      {macros.length === 0 && (
        <p className="macro-empty">
          Monte uma rolagem e toque no marcador ao lado de Rolar. Ela fica aqui, a um
          toque.
        </p>
      )}

      {!organizing && macros.length > 0 && (
        <div className="macro-grid">
          {macros.map((macro) => {
            const profile = profileOf(macro);
            const broken = macro.kind !== "notation" && !profile;
            return (
              <button
                key={macro.id}
                type="button"
                className="macro-button"
                disabled={disabled || broken}
                onClick={() => onRun(macro)}
              >
                <MacroBadge look={macro} />
                <span className="macro-text">
                  <span className="macro-name">{macro.name}</span>
                  <span className="macro-detail">{describeMacro(macro, profile)}</span>
                </span>
              </button>
            );
          })}
        </div>
      )}

      {organizing && (
        <>
          <ul className="macro-list" ref={drag.listRef}>
            {macros.map((macro, i) => (
              <li
                key={macro.id}
                className={drag.draggingId === macro.id ? "macro-row is-dragging" : "macro-row"}
              >
                {/* As setas continuam: arrastar nao serve pra teclado, leitor
                    de tela nem mao tremula. */}
                <span
                  className="macro-grip"
                  title="Arrastar"
                  aria-hidden
                  onPointerDown={(e) => drag.start(e, macro.id, i)}
                >
                  <GripIcon />
                </span>
                <MacroBadge look={macro} />
                <span className="macro-row-text">
                  <span className="macro-name">{macro.name}</span>
                  <span className="macro-detail">
                    {describeMacro(macro, profileOf(macro))}
                  </span>
                </span>
                <button
                  type="button"
                  className="icon-button"
                  aria-label={`Subir ${macro.name}`}
                  disabled={i === 0}
                  onClick={() => store.move(macro.id, -1)}
                >
                  <ArrowUpIcon />
                </button>
                <button
                  type="button"
                  className="icon-button"
                  aria-label={`Descer ${macro.name}`}
                  disabled={i === macros.length - 1}
                  onClick={() => store.move(macro.id, 1)}
                >
                  <ArrowDownIcon />
                </button>
                <button
                  type="button"
                  className="icon-button"
                  aria-label={`Editar ${macro.name}`}
                  disabled={macro.kind !== "notation" && !profileOf(macro)}
                  onClick={() => {
                    setOrganizing(false);
                    onEdit(macro);
                  }}
                >
                  <PencilIcon />
                </button>
                <button
                  type="button"
                  className={
                    confirming === macro.id ? "macro-delete is-danger" : "icon-button macro-delete"
                  }
                  aria-label={
                    confirming === macro.id
                      ? `Confirmar apagar ${macro.name}`
                      : `Apagar ${macro.name}`
                  }
                  onClick={() => {
                    if (confirming !== macro.id) {
                      setConfirming(macro.id);
                      return;
                    }
                    setConfirming(null);
                    store.remove(macro.id);
                  }}
                >
                  {confirming === macro.id ? "Apagar?" : <TrashIcon />}
                </button>
              </li>
            ))}
          </ul>
          <MacroTransfer store={store} />
        </>
      )}
      {error !== null && <p className="error">{error}</p>}
    </section>
  );
}

// Levar as rolagens pro app Android ou outro navegador. Texto copiado e
// colado, sem conta nem servidor: o escopo do projeto e sala anonima
// (AGENTS.md), e isto resolve sem guardar nada de ninguem.
function MacroTransfer({ store }: { store: MacroStore }) {
  const [pasted, setPasted] = useState("");
  const [message, setMessage] = useState<string | null>(null);

  const copy = async () => {
    if (await copyText(exportMacros(store.macros))) {
      setMessage("Copiado. Cole no Rolaí do outro aparelho.");
    } else {
      // Sem permissao (ou sem clipboard): entrega o texto pra copiar a mao.
      setPasted(exportMacros(store.macros));
      setMessage("Não deu pra copiar sozinho. O texto está no campo abaixo.");
    }
  };

  const importPasted = () => {
    let result: ReturnType<MacroStore["importText"]>;
    try {
      result = store.importText(pasted);
    } catch (err) {
      setMessage(err instanceof Error ? err.message : String(err));
      return;
    }
    if (result === null) {
      setMessage("Esse texto não é uma lista de rolagens do Rolaí.");
      return;
    }
    const { added, left } = result;
    if (added === 0 && left === 0) {
      setPasted("");
      setMessage("Você já tinha todas essas rolagens.");
      return;
    }
    const imported = `${added} ${added === 1 ? "rolagem importada" : "rolagens importadas"}.`;
    if (left === 0) {
      setPasted("");
      setMessage(imported);
      return;
    }
    // O texto fica no campo: apagando alguma, e so importar de novo.
    setMessage(
      `${imported} ${left} não ${left === 1 ? "coube" : "couberam"}: o limite é ${MAX_MACROS}.`,
    );
  };

  return (
    <div className="macro-transfer">
      <p className="settings-hint">
        Pra usar no app Android ou em outro navegador, copie aqui e cole lá.
      </p>
      {store.macros.length > 0 && (
        <button type="button" className="button-secondary" onClick={() => void copy()}>
          <CopyIcon />
          Copiar todas
        </button>
      )}
      <textarea
        rows={2}
        value={pasted}
        aria-label="Rolagens copiadas de outro aparelho"
        placeholder="Cole aqui o que você copiou"
        onChange={(e) => setPasted(e.target.value)}
      />
      <button
        type="button"
        className="button-secondary"
        disabled={pasted.trim() === ""}
        onClick={importPasted}
      >
        Importar
      </button>
      {message !== null && (
        <p className="settings-hint" role="status">
          {message}
        </p>
      )}
    </div>
  );
}
