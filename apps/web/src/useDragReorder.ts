// Arrastar pra reordenar uma lista vertical, com mouse, dedo ou caneta.
//
// Durante o gesto o DOM NAO muda de ordem: a linha segue o ponteiro e as
// outras abrem espaco por `transform`. Reordenar de verdade a cada passo
// tiraria do documento o elemento que esta sendo tocado, e o gesto morreria
// no meio. A ordem nova so e gravada ao soltar.

import { useCallback, useEffect, useRef, useState } from "react";
import type { PointerEvent as ReactPointerEvent } from "react";

// Perto da borda da tela a pagina rola sozinha: com o dedo na alca nao ha
// outro jeito de alcancar o resto de uma lista comprida.
const EDGE_PX = 70;
const SCROLL_PX = 9;

/** Onde a linha cai: quantas das outras tem o meio acima do meio dela. */
export function dropIndex(
  rows: readonly { top: number; height: number }[],
  from: number,
  offset: number,
): number {
  const dragged = rows[from];
  if (!dragged) return from;
  const middle = dragged.top + dragged.height / 2 + offset;
  return rows.filter((r, i) => i !== from && r.top + r.height / 2 < middle).length;
}

export function useDragReorder(onDrop: (id: string, index: number) => void) {
  const listRef = useRef<HTMLUListElement>(null);
  const cleanupRef = useRef<(() => void) | null>(null);
  const [draggingId, setDraggingId] = useState<string | null>(null);

  useEffect(() => () => cleanupRef.current?.(), []);

  const start = useCallback(
    (event: ReactPointerEvent, id: string, from: number) => {
      const list = listRef.current;
      if (!list || event.button !== 0 || cleanupRef.current) return;
      event.preventDefault();
      const items = [...list.children] as HTMLElement[];
      const rows = items.map((el) => ({ top: el.offsetTop, height: el.offsetHeight }));
      const step = rows[1] ? rows[1].top - rows[0]!.top - rows[0]!.height : 0;
      const pointerId = event.pointerId;
      // Medido contra a lista, nao contra a pagina: na barra lateral fixa a
      // pagina rola e a lista fica parada, e a linha fugiria do ponteiro.
      const inList = (y: number) => y - list.getBoundingClientRect().top;
      const startY = inList(event.clientY);
      let pointerY = event.clientY;
      let to = from;
      let frame = 0;
      setDraggingId(id);

      const autoScroll = () => {
        const direction =
          pointerY < EDGE_PX ? -1 : pointerY > window.innerHeight - EDGE_PX ? 1 : 0;
        const before = window.scrollY;
        if (direction !== 0) window.scrollBy(0, direction * SCROLL_PX);
        if (window.scrollY !== before) place();
        frame = requestAnimationFrame(autoScroll);
      };

      const move = (e: PointerEvent) => {
        if (e.pointerId !== pointerId) return;
        pointerY = e.clientY;
        place();
      };
      const place = () => {
        const offset = inList(pointerY) - startY;
        to = dropIndex(rows, from, offset);
        const room = rows[from]!.height + step;
        items.forEach((el, i) => {
          let shift = 0;
          if (i === from) shift = offset;
          else if (i > from && i <= to) shift = -room;
          else if (i < from && i >= to) shift = room;
          el.style.transform = shift === 0 ? "" : `translateY(${shift}px)`;
        });
      };
      const finish = (drop: boolean) => {
        cancelAnimationFrame(frame);
        window.removeEventListener("pointermove", move);
        window.removeEventListener("pointerup", up);
        window.removeEventListener("pointercancel", cancel);
        cleanupRef.current = null;
        for (const el of items) el.style.transform = "";
        setDraggingId(null);
        if (drop && to !== from) onDrop(id, to);
      };
      const up = (e: PointerEvent) => {
        if (e.pointerId === pointerId) finish(true);
      };
      const cancel = (e: PointerEvent) => {
        if (e.pointerId === pointerId) finish(false);
      };
      window.addEventListener("pointermove", move);
      window.addEventListener("pointerup", up);
      window.addEventListener("pointercancel", cancel);
      cleanupRef.current = () => finish(false);
      frame = requestAnimationFrame(autoScroll);
    },
    [onDrop],
  );

  return { listRef, draggingId, start };
}
