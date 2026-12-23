// Copiar pra area de transferencia, inclusive dentro de um iframe.
//
// `navigator.clipboard` exige que a pagina de fora libere
// (`allow="clipboard-write"`) e nem existe fora de contexto seguro. O
// execCommand antigo nao pede nada alem do clique, entao fica de reserva.

function copyBySelection(text: string): boolean {
  const field = document.createElement("textarea");
  field.value = text;
  field.readOnly = true;
  field.style.position = "fixed";
  field.style.opacity = "0";
  const focused = document.activeElement as HTMLElement | null;
  // Ao lado do botao clicado, nao no body: num <dialog> modal o resto da
  // pagina e inerte e nao aceita foco.
  (focused?.parentElement ?? document.body).append(field);
  field.select();
  try {
    return document.execCommand("copy");
  } catch {
    return false;
  } finally {
    field.remove();
    focused?.focus();
  }
}

/** false = o navegador nao deixou; quem chama mostra o texto pra copiar a mao. */
export async function copyText(text: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(text);
    return true;
  } catch {
    return copyBySelection(text);
  }
}
