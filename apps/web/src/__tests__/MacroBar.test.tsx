// Rolagens salvas dentro do RollPanel, com o armazenamento de verdade.
import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { useState } from "react";
import type { RollResult } from "@rolai/rules-engine";
import { RollPanel } from "../components/RollPanel";
import { getProfile } from "../profiles";
import { useMacros } from "../useMacros";
import { addMacro, loadMacros, saveMacros } from "../macros";
import type { Macro } from "../macros";

const onRoll = vi.fn<(result: RollResult) => void>();

function Harness({ system }: { system?: string }) {
  const macros = useMacros();
  const [editing, setEditing] = useState<Macro | null>(null);
  const [nonce, setNonce] = useState(0);
  return (
    <RollPanel
      key={nonce}
      profile={system ? getProfile(system) : undefined}
      onRoll={onRoll}
      macros={macros}
      editing={editing}
      onEditMacro={(m) => {
        setEditing(m);
        setNonce((n) => n + 1);
      }}
      onEditDone={() => setEditing(null)}
    />
  );
}

const button = (name: string | RegExp) => screen.getByRole("button", { name });
const notation = () => screen.getByLabelText<HTMLInputElement>("Notação");

beforeEach(() => {
  onRoll.mockClear();
  window.localStorage.clear();
});

describe("rolagens salvas no painel", () => {
  it("salva o que esta montado e rola com um toque", async () => {
    render(<Harness />);
    fireEvent.change(notation(), { target: { value: "1d20+5" } });
    fireEvent.click(button("Salvar rolagem"));
    fireEvent.change(screen.getByLabelText("Nome da rolagem"), { target: { value: "Ataque" } });
    fireEvent.click(button("Salvar"));
    // Mexer no compositor depois nao muda a rolagem salva.
    fireEvent.change(notation(), { target: { value: "3d6" } });
    fireEvent.click(button(/^Ataque/));
    await waitFor(() => expect(onRoll).toHaveBeenCalledTimes(1));
    expect(onRoll.mock.calls[0]![0].notation).toBe("1d20+5");
  });

  it("Enter no nome salva e NAO rola; nome vazio usa a sugestao", () => {
    render(<Harness />);
    fireEvent.click(button("Salvar rolagem"));
    const allowed = fireEvent.keyDown(screen.getByLabelText("Nome da rolagem"), { key: "Enter" });
    expect(allowed).toBe(false); // preventDefault: o form nao submete
    expect(loadMacros(window.localStorage).map((m) => m.name)).toEqual(["2d6"]);
    expect(onRoll).not.toHaveBeenCalled();
  });

  it("notacao invalida nao e salva", () => {
    render(<Harness />);
    fireEvent.change(notation(), { target: { value: "banana" } });
    fireEvent.click(button("Salvar rolagem"));
    fireEvent.click(button("Salvar"));
    expect(loadMacros(window.localStorage)).toEqual([]);
    expect(document.querySelector(".error")).not.toBeNull();
  });

  it("rola macro de OUTRO sistema sem trocar o ativo", async () => {
    saveMacros(
      window.localStorage,
      addMacro([], "Agir", { kind: "profile", system: "pbta", inputs: { mod: "2" } }),
    );
    render(<Harness system="ironsworn" />);
    fireEvent.click(button(/^Agir/));
    await waitFor(() => expect(onRoll).toHaveBeenCalledTimes(1));
    expect(onRoll.mock.calls[0]![0]).toMatchObject({ profile: "pbta", notation: "2d6+2" });
  });

  // A familia de bug do AGENTS.md: rolar de novo com valor velho.
  it("macro do sistema ativo preenche o formulario com o que rolou", async () => {
    saveMacros(
      window.localStorage,
      addMacro([], "Agir", { kind: "profile", system: "pbta", inputs: { mod: "3" } }),
    );
    render(<Harness system="pbta" />);
    fireEvent.click(button(/^Agir/));
    await waitFor(() => expect(onRoll).toHaveBeenCalledTimes(1));
    expect(screen.getByLabelText<HTMLInputElement>("Modificador").value).toBe("3");
  });

  it("editar abre preenchido e atualiza a mesma; apagar pede confirmacao", () => {
    saveMacros(
      window.localStorage,
      addMacro([], "Ataque", { kind: "notation", notation: "1d20+5" }),
    );
    render(<Harness />);
    fireEvent.click(button("Organizar"));
    fireEvent.click(button("Editar Ataque"));
    expect(notation().value).toBe("1d20+5");
    fireEvent.change(notation(), { target: { value: "1d20+7" } });
    fireEvent.click(button("Atualizar"));
    expect(loadMacros(window.localStorage)).toMatchObject([
      { name: "Ataque", notation: "1d20+7" },
    ]);
    expect(notation().value).toBe("1d20+7");

    fireEvent.click(button("Organizar"));
    fireEvent.click(button("Apagar Ataque"));
    expect(loadMacros(window.localStorage)).toHaveLength(1);
    fireEvent.click(button("Confirmar apagar Ataque"));
    expect(loadMacros(window.localStorage)).toEqual([]);
  });

  it("rolar outra salva encerra a edicao, em vez de gravar por cima", async () => {
    let list = addMacro([], "A", { kind: "profile", system: "pbta", inputs: { mod: "1" } });
    list = addMacro(list, "B", { kind: "profile", system: "pbta", inputs: { mod: "3" } });
    saveMacros(window.localStorage, list);
    render(<Harness system="pbta" />);
    fireEvent.click(button("Organizar"));
    fireEvent.click(button("Editar A"));
    expect(button("Atualizar")).toBeTruthy();
    fireEvent.click(button(/^B/));
    await waitFor(() => expect(onRoll).toHaveBeenCalledTimes(1));
    expect(screen.queryByRole("button", { name: "Atualizar" })).toBeNull();
    expect(loadMacros(window.localStorage)[0]).toMatchObject({ name: "A", inputs: { mod: "1" } });
  });

  it("atualizar uma que foi apagada guarda como nova", () => {
    saveMacros(window.localStorage, addMacro([], "A", { kind: "notation", notation: "2d6" }));
    render(<Harness />);
    fireEvent.click(button("Organizar"));
    fireEvent.click(button("Editar A"));
    saveMacros(window.localStorage, []);
    fireEvent.click(button("Atualizar"));
    expect(loadMacros(window.localStorage)).toMatchObject([{ name: "A", notation: "2d6" }]);
  });

  it("importa o texto colado", () => {
    render(<Harness />);
    const secao = within(screen.getByRole("region", { name: "Rolagens salvas" }));
    fireEvent.click(secao.getByRole("button", { name: "Importar" }));
    fireEvent.change(secao.getByRole("textbox"), {
      target: {
        value: '{"rolai":"macros","v":1,"macros":[{"name":"Dano","kind":"notation","notation":"2d8"}]}',
      },
    });
    fireEvent.click(secao.getByRole("button", { name: "Importar" }));
    expect(secao.getByText("1 rolagem importada.")).toBeTruthy();
    expect(loadMacros(window.localStorage)).toHaveLength(1);
  });

  // Abria abaixo da dobra e o clique parecia nao fazer nada.
  it("abrir a grade de icones leva a pagina ate ela", () => {
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll;
    vi.stubGlobal("matchMedia", () => ({ matches: false }));
    try {
      render(<Harness />);
      fireEvent.click(button("Salvar rolagem"));
      scroll.mockClear();
      fireEvent.click(button("Ícone e cor"));
      expect(scroll).toHaveBeenCalledTimes(1);
    } finally {
      delete (Element.prototype as Partial<Element>).scrollIntoView;
      vi.unstubAllGlobals();
    }
  });

  it("icone e cor escolhidos ficam na rolagem salva", () => {
    render(<Harness />);
    fireEvent.click(button("Salvar rolagem"));
    fireEvent.click(button("Ícone e cor"));
    fireEvent.click(button("Espada"));
    fireEvent.click(button("Vermelho"));
    fireEvent.click(button("Salvar"));
    expect(loadMacros(window.localStorage)).toMatchObject([
      { icon: "espada", color: "vermelho" },
    ]);
    // Abrir pra editar e atualizar sem mexer nao pode perder a escolha.
    fireEvent.click(button("Organizar"));
    fireEvent.click(button("Editar 2d6"));
    fireEvent.click(button("Atualizar"));
    expect(loadMacros(window.localStorage)).toMatchObject([
      { icon: "espada", color: "vermelho" },
    ]);
  });
});
