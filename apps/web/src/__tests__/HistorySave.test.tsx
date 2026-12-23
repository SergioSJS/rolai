// Salvar uma rolagem a partir do historico.
import { beforeEach, describe, expect, it } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import type { RollResult } from "@rolai/rules-engine";
import { HistoryList } from "../components/HistoryList";
import { loadMacros } from "../macros";
import { rememberSource } from "../rollSources";
import { useMacros } from "../useMacros";
import type { HistoryEntry } from "../room/reducer";

const result = (extra: Partial<RollResult>): RollResult => ({
  notation: "1d20+5",
  groups: { roll: { rolls: [10], modifier: 5, total: 15 } },
  timestamp: "2026-08-05T12:00:00.000Z",
  ...extra,
});
const entry = (r: RollResult): HistoryEntry =>
  ({ type: "roll", player: "Ana", result: r }) as HistoryEntry;

function Harness({ entries }: { entries: HistoryEntry[] }) {
  return <HistoryList entries={entries} macros={useMacros()} />;
}

beforeEach(() => window.localStorage.clear());

describe("salvar pelo historico", () => {
  it("notacao livre se salva, inclusive a de outra pessoa", () => {
    render(<Harness entries={[entry(result({}))]} />);
    fireEvent.click(screen.getByRole("button", { name: "Salvar rolagem 1d20+5" }));
    fireEvent.change(screen.getByLabelText("Nome da rolagem"), { target: { value: "Ataque" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar" }));
    expect(loadMacros(window.localStorage)).toMatchObject([
      { name: "Ataque", kind: "notation", notation: "1d20+5" },
    ]);
    expect(screen.getByRole("status").textContent).toContain("Ataque");
  });

  it("rolagem de sistema volta com os campos que a geraram", () => {
    const r = result({ profile: "pbta", notation: "2d6+3" });
    rememberSource(window.localStorage, r.timestamp, {
      kind: "profile",
      system: "pbta",
      inputs: { mod: "3", push_dano: "1" },
    });
    render(<Harness entries={[entry(r)]} />);
    fireEvent.click(screen.getByRole("button", { name: /^Salvar rolagem/ }));
    fireEvent.click(screen.getByRole("button", { name: "Salvar" }));
    const [macro] = loadMacros(window.localStorage);
    expect(macro).toMatchObject({ kind: "profile", system: "pbta" });
    expect(macro).toHaveProperty("inputs", { mod: "3" });
  });

  it("armazenamento cheio nao derruba a rolagem", () => {
    const cheio = {
      getItem: () => null,
      setItem: () => {
        throw new Error("QuotaExceededError");
      },
    };
    expect(() =>
      rememberSource(cheio, "t", { kind: "notation", notation: "1d6" }),
    ).not.toThrow();
  });

  // Virar notacao solta perderia o desfecho, parecendo certo.
  it("rolagem de sistema sem os campos nao oferece salvar", () => {
    render(<Harness entries={[entry(result({ profile: "pbta" }))]} />);
    expect(screen.queryByRole("button")).toBeNull();
  });
});
