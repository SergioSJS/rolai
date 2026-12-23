import { describe, expect, it } from "vitest";
import {
  addMacro,
  assertRollable,
  describeMacro,
  exportMacros,
  importMacros,
  moveMacroTo,
  loadMacros,
  macroInputs,
  MAX_MACROS,
  moveMacro,
  removeMacro,
  saveMacros,
  suggestName,
  updateMacro,
} from "../macros";
import type { Macro } from "../macros";
import { dropIndex } from "../useDragReorder";
import { getProfile } from "../profiles";
import type { StorageLike } from "../settings";

function memoryStorage(initial: Record<string, string> = {}): StorageLike {
  const data = new Map(Object.entries(initial));
  return {
    getItem: (key) => data.get(key) ?? null,
    setItem: (key, value) => void data.set(key, value),
  } as StorageLike;
}

const ATAQUE = { kind: "notation", notation: "1d20+5" } as const;

describe("macros: guardar", () => {
  it("salva e le de volta os tres formatos", () => {
    const storage = memoryStorage();
    let macros = addMacro([], "Ataque", ATAQUE);
    macros = addMacro(macros, "Agir", { kind: "profile", system: "pbta", inputs: { mod: "2" } });
    macros = addMacro(macros, "Furtividade", {
      kind: "overlay",
      system: "roll_under",
      notation: "1d100",
      inputs: { target: "45" },
    });
    saveMacros(storage, macros);
    expect(loadMacros(storage)).toEqual(macros);
  });

  it("storage corrompido vira lista vazia, item invalido so some ele", () => {
    expect(loadMacros(memoryStorage({ "rolai.macros": "{{{" }))).toEqual([]);
    const raw = JSON.stringify({
      v: 1,
      macros: [
        { id: "a", name: "boa", kind: "notation", notation: "2d6" },
        { id: "b", name: "sem notacao", kind: "notation" },
        { id: "c", kind: "notation", notation: "2d6" },
        { id: "d", name: "formato do futuro", kind: "tabela", notation: "2d6" },
        null,
      ],
    });
    expect(loadMacros(memoryStorage({ "rolai.macros": raw })).map((m) => m.name)).toEqual(["boa"]);
  });

  it("ids repetidos sao separados: apagar uma nao leva a outra", () => {
    const item = { id: "x", name: "a", kind: "notation", notation: "2d6" };
    const raw = JSON.stringify({ v: 1, macros: [item, { ...item, name: "b" }] });
    const macros = loadMacros(memoryStorage({ "rolai.macros": raw }));
    expect(removeMacro(macros, macros[0]!.id).map((m) => m.name)).toEqual(["b"]);
  });

  it("nao guarda a escrituracao do Forçar", () => {
    const [macro] = addMacro([], "Forbidden", {
      kind: "profile",
      system: "yze_fbl",
      inputs: { base: "4", push_base_ones: "2" },
    });
    expect(macro).toMatchObject({ inputs: { base: "4" } });
    expect(JSON.stringify(macro)).not.toContain("push_");
  });

  it("respeita o teto", () => {
    let macros: Macro[] = [];
    for (let i = 0; i < MAX_MACROS + 3; i++) macros = addMacro(macros, `m${i}`, ATAQUE);
    expect(macros).toHaveLength(MAX_MACROS);
  });
});

describe("macros: organizar", () => {
  const base = ["a", "b", "c"].reduce<Macro[]>((acc, n) => addMacro(acc, n, ATAQUE), []);
  const names = (macros: Macro[]) => macros.map((m) => m.name).join("");

  it("move uma posicao e para nas pontas", () => {
    expect(names(moveMacro(base, base[0]!.id, 1))).toBe("bac");
    expect(names(moveMacro(base, base[2]!.id, -1))).toBe("acb");
    expect(names(moveMacro(base, base[0]!.id, -1))).toBe("abc");
    expect(names(moveMacro(base, base[2]!.id, 1))).toBe("abc");
  });

  it("atualizar mantem id e posicao, e troca o formato inteiro", () => {
    const next = updateMacro(base, base[1]!.id, "B", {
      kind: "profile",
      system: "pbta",
      inputs: { mod: "1" },
    });
    expect(names(next)).toBe("aBc");
    expect(next[1]).toEqual({
      id: base[1]!.id,
      name: "B",
      kind: "profile",
      system: "pbta",
      inputs: { mod: "1" },
    });
  });
});

describe("macros: levar pra outro aparelho", () => {
  it("vai e volta, e colar duas vezes nao duplica", () => {
    const origem = addMacro([], "Ataque", ATAQUE);
    const primeira = importMacros([], exportMacros(origem))!;
    expect(primeira.added).toBe(1);
    expect(primeira.macros[0]).toMatchObject({ name: "Ataque", ...ATAQUE });
    expect(importMacros(primeira.macros, exportMacros(origem))!.added).toBe(0);
  });

  it("aceita numero nos inputs, que e como o Android grava", () => {
    const texto = JSON.stringify({
      rolai: "macros",
      v: 1,
      macros: [{ name: "Agir", kind: "profile", system: "pbta", inputs: { mod: 2 } }],
    });
    expect(importMacros([], texto)!.macros[0]).toMatchObject({ inputs: { mod: "2" } });
  });

  it("recusa texto qualquer", () => {
    expect(importMacros([], "oi")).toBeNull();
    expect(importMacros([], "[]")).toBeNull();
    expect(importMacros([], '{"macros":[]}')).toBeNull();
  });
});

describe("macros: apresentacao e validacao", () => {
  it("descreve o que rola, sem citar campo vazio ou zerado", () => {
    const [livre] = addMacro([], "x", ATAQUE);
    expect(describeMacro(livre!)).toBe("1d20+5");
    const pbta = getProfile("pbta")!;
    const [agir] = addMacro([], "x", { kind: "profile", system: "pbta", inputs: { mod: "2" } });
    expect(describeMacro(agir!, pbta)).toMatch(/^PbtA.*, .* 2$/);
    expect(describeMacro(agir!)).toBe("sistema indisponível");
    const [pool] = addMacro([], "x", {
      kind: "profile",
      system: "yze_alien",
      inputs: { base: "1", estresse: "0", dificuldade: "1" },
    });
    expect(describeMacro(pool!, getProfile("yze_alien"))).toBe(
      "YZ Alien, Base 1, Dificuldade 1",
    );
  });

  it("sugere nome curto", () => {
    expect(suggestName(ATAQUE)).toBe("1d20+5");
    const nome = (system: string) =>
      suggestName({ kind: "profile", system, inputs: {} }, getProfile(system));
    expect(nome("ironsworn")).toBe("Ironsworn");
    expect(nome("yze_alien")).toBe("YZ Alien");
  });

  it("recusa antes de guardar o que nao rolaria", () => {
    expect(() => assertRollable(ATAQUE)).not.toThrow();
    expect(() => assertRollable({ kind: "notation", notation: "banana" })).toThrow();
    expect(() =>
      assertRollable({ kind: "profile", system: "pbta", inputs: { mod: "" } }, getProfile("pbta")),
    ).toThrow(/precisa ser um numero/);
  });
});

describe("macros: icone e cor", () => {
  const nota = { kind: "notation", notation: "1d20" } as const;

  it("atravessam guardar, exportar e importar", () => {
    const lista = addMacro([], "Ataque", nota, { icon: "espada", color: "vermelho" });
    expect(lista[0]).toMatchObject({ icon: "espada", color: "vermelho" });
    expect(importMacros([], exportMacros(lista))!.macros[0]).toMatchObject({
      name: "Ataque",
      icon: "espada",
      color: "vermelho",
    });
  });

  it("id desconhecido some, a rolagem fica", () => {
    const texto =
      '{"macros":[{"name":"X","kind":"notation","notation":"1d6","icon":"nave","color":7}]}';
    const [macro] = importMacros([], texto)!.macros;
    expect(macro).toMatchObject({ name: "X", notation: "1d6" });
    expect(macro).not.toHaveProperty("icon");
    expect(macro).not.toHaveProperty("color");
  });

  it("atualizar sem escolher nada tira o que havia", () => {
    const lista = addMacro([], "A", nota, { icon: "fogo" });
    expect(updateMacro(lista, lista[0]!.id, "A", nota, {})[0]).not.toHaveProperty("icon");
  });

  it("repintada continua sendo a mesma rolagem ao importar", () => {
    const lista = addMacro([], "A", nota);
    const repintada = addMacro([], "A", nota, { color: "azul" });
    expect(importMacros(lista, exportMacros(repintada))!.added).toBe(0);
  });
});

describe("macros: arrastar", () => {
  const nomes = (l: Macro[]) => l.map((m) => m.name).join("");
  const abc = ["A", "B", "C", "D"].reduce<Macro[]>(
    (l, n) => addMacro(l, n, { kind: "notation", notation: "1d6" }),
    [],
  );

  it("leva pra posicao pedida, e fora da lista nao mexe", () => {
    expect(nomes(moveMacroTo(abc, abc[0]!.id, 2))).toBe("BCAD");
    expect(nomes(moveMacroTo(abc, abc[3]!.id, 0))).toBe("DABC");
    expect(moveMacroTo(abc, abc[1]!.id, 9)).toBe(abc);
    expect(moveMacroTo(abc, "outro", 0)).toBe(abc);
  });

  it("dropIndex troca so depois de passar do meio da vizinha", () => {
    const linhas = [0, 50, 100].map((top) => ({ top, height: 40 }));
    expect(dropIndex(linhas, 0, 49)).toBe(0);
    expect(dropIndex(linhas, 0, 51)).toBe(1);
    expect(dropIndex(linhas, 0, 500)).toBe(2);
    expect(dropIndex(linhas, 2, -500)).toBe(0);
  });
});

describe("limites e campos vazios", () => {
  it("importar conta o que nao coube", () => {
    let cheia: Macro[] = [];
    for (let i = 0; i < MAX_MACROS - 1; i++) cheia = addMacro(cheia, `m${i}`, ATAQUE);
    let novas: Macro[] = [];
    for (let i = 0; i < 3; i++) novas = addMacro(novas, `n${i}`, ATAQUE);
    expect(importMacros(cheia, exportMacros(novas))).toMatchObject({ added: 1, left: 2 });
  });

  it("notacao maior que o que se le de volta e recusada", () => {
    const notation = Array(80).fill("1d6").join("+");
    expect(() => assertRollable({ kind: "notation", notation })).toThrow(/longa demais/);
  });

  it("campo opcional ausente fica vazio, obrigatorio ganha o padrao", () => {
    const inputs = macroInputs(getProfile("yze")!, {});
    expect(inputs["dificuldade"]).toBe("");
    expect(macroInputs(getProfile("d20")!, { dc: "10" })).toMatchObject({ dc: "10", mod: "0" });
  });
});
