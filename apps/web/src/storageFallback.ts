// Com cookies de terceiros bloqueados, o navegador pode recusar o
// localStorage de uma pagina dentro de iframe — e recusa ja na LEITURA de
// `window.localStorage`, com excecao, o que deixava a tela branca. Aqui ele e
// trocado por um em memoria: tudo funciona, so nao fica guardado.

class MemoryStorage implements Storage {
  private readonly data = new Map<string, string>();
  get length(): number {
    return this.data.size;
  }
  clear(): void {
    this.data.clear();
  }
  getItem(key: string): string | null {
    return this.data.get(key) ?? null;
  }
  key(index: number): string | null {
    return [...this.data.keys()][index] ?? null;
  }
  removeItem(key: string): void {
    this.data.delete(key);
  }
  setItem(key: string, value: string): void {
    this.data.set(key, String(value));
  }
}

/** Chamar antes de montar o app. */
export function ensureStorage(target: Window = window): void {
  try {
    // null: WebView com armazenamento desligado.
    if (target.localStorage !== null) return;
  } catch {
    // segue pra troca
  }
  Object.defineProperty(target, "localStorage", {
    value: new MemoryStorage(),
    configurable: true,
  });
}
