// O que muda quando o Rolai roda dentro do iframe de outro site.
import { afterEach, describe, expect, it, vi } from "vitest";
import { copyText } from "../clipboard";
import { ensureStorage } from "../storageFallback";

const execCommand = vi.fn<(command: string) => boolean>();

function setup(writeText: (() => Promise<void>) | undefined, legacy: boolean) {
  vi.stubGlobal("navigator", { clipboard: writeText && { writeText } });
  execCommand.mockReset().mockReturnValue(legacy);
  Object.defineProperty(document, "execCommand", { value: execCommand, configurable: true });
}

afterEach(() => vi.unstubAllGlobals());

describe("dentro de um iframe", () => {
  it("copia pelo caminho antigo quando a pagina de fora nao liberou", async () => {
    setup(() => Promise.reject(new Error("NotAllowedError")), true);
    expect(await copyText("link")).toBe(true);
    expect(execCommand).toHaveBeenCalledWith("copy");
    expect(document.querySelector("textarea")).toBeNull();
  });

  it("sem clipboard nenhum, avisa em vez de falhar calado", async () => {
    setup(undefined, false);
    expect(await copyText("link")).toBe(false);
  });

  it("armazenamento recusado vira memoria, e o liberado nao e tocado", () => {
    const blocked = Object.defineProperty({}, "localStorage", {
      get: () => {
        throw new Error("SecurityError");
      },
      configurable: true,
    }) as Window;
    ensureStorage(blocked);
    blocked.localStorage.setItem("a", "1");
    expect(blocked.localStorage.getItem("a")).toBe("1");
    expect(blocked.localStorage.getItem("b")).toBeNull();

    const original = window.localStorage;
    ensureStorage();
    expect(window.localStorage).toBe(original);
  });
});
