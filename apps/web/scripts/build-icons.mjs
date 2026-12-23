// Gera TODOS os icones do Rolai a partir de um d20 3D de verdade:
//   npm run build:icons -w @rolai/web
//
// Antes cada um era desenhado a mao (favicon, adaptive icon, bolha do
// overlay, logo da barra), portado de um pro outro, e o do launcher acabou
// com uma faceta torta que so existia de um lado. Aqui a geometria e
// calculada: icosaedro inclinado, luz do alto a esquerda, facetas
// projetadas. Mudou o desenho, muda aqui e roda de novo.

import { copyFileSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { chromium } from "@playwright/test";

const web = join(dirname(fileURLToPath(import.meta.url)), "..");
const res = join(web, "../android/app/src/main/res/drawable");

// ---------- geometria ----------

const sub = (a, b) => a.map((v, i) => v - b[i]);
const dot = (a, b) => a.reduce((s, v, i) => s + v * b[i], 0);
const cross = (a, b) => [
  a[1] * b[2] - a[2] * b[1],
  a[2] * b[0] - a[0] * b[2],
  a[0] * b[1] - a[1] * b[0],
];
const unit = (a) => a.map((v) => v / Math.hypot(...a));
const mean = (ps) => ps[0].map((_, k) => ps.reduce((s, p) => s + p[k], 0) / ps.length);

const PHI = (1 + Math.sqrt(5)) / 2;
const raw = [];
for (const a of [-1, 1]) for (const b of [-PHI, PHI]) raw.push([0, a, b], [a, b, 0], [b, 0, a]);
const isEdge = (i, j) => Math.abs(Math.hypot(...sub(raw[i], raw[j])) - 2) < 1e-6;
const faces = [];
for (let i = 0; i < 12; i++)
  for (let j = i + 1; j < 12; j++)
    for (let k = j + 1; k < 12; k++)
      if (isEdge(i, j) && isEdge(j, k) && isEdge(i, k)) faces.push([i, j, k]);

// Uma face de frente pra camera, vertice pra cima; depois inclina de leve.
// Ate ~19 graus aparecem sempre as mesmas 10 faces — passar disso traz
// lascas finas na borda, que em 48px viram sujeira.
const front = unit(mean(faces[0].map((i) => raw[i])));
const top = unit(raw[faces[0][0]]);
const up = unit(sub(top, front.map((v) => v * dot(top, front))));
const right = cross(up, front);
const spin = ([i, j], angle) => (p) => {
  const q = [...p];
  q[i] = p[i] * Math.cos(angle) - p[j] * Math.sin(angle);
  q[j] = p[i] * Math.sin(angle) + p[j] * Math.cos(angle);
  return q;
};
const tilt = [spin([1, 2], -0.14), spin([0, 2], 0.18), spin([0, 1], -0.2)];
const points = raw
  .map(unit)
  .map((p) => [dot(p, right), dot(p, up), dot(p, front)])
  .map((p) => tilt.reduce((q, turn) => turn(q), p));

const LIGHT = unit([-0.45, 0.75, 0.65]);
const visible = faces
  .map((f) => {
    const p = f.map((i) => points[i]);
    let n = unit(cross(sub(p[1], p[0]), sub(p[2], p[0])));
    if (dot(n, mean(p)) < 0) n = n.map((v) => -v);
    return { p: p.map(([x, y]) => [x, -y]), z: n[2], light: Math.max(0, dot(n, LIGHT)) };
  })
  .filter((f) => f.z > 0);
if (visible.length !== 10) throw new Error(`esperava 10 facetas, vieram ${visible.length}`);
const lights = visible.map((f) => f.light);
const [dim, bright] = [Math.min(...lights), Math.max(...lights)];

// Encolhe o triangulo por `gap` em cada lado: a fresta entre facetas e
// buraco de verdade, e funciona em icone de uma cor so.
function inset(tri, gap) {
  const [a, b, c] = tri;
  const len = (p, q) => Math.hypot(...sub(p, q));
  const [la, lb, lc] = [len(b, c), len(c, a), len(a, b)];
  const per = la + lb + lc;
  const inner = [0, 1].map((k) => (la * a[k] + lb * b[k] + lc * c[k]) / per);
  const s = (la + lb + lc) / 2;
  const radius = Math.sqrt(((s - la) * (s - lb) * (s - lc)) / s);
  const f = Math.max(0, 1 - gap / radius);
  return tri.map((p) => p.map((v, k) => inner[k] + (v - inner[k]) * f));
}

/** Facetas como { d, t }: caminho e claridade 0..1. */
function facets(center, radius, gap) {
  return visible.map((f) => {
    const tri = f.p.map((p) => p.map((v) => center + v * radius));
    const d = inset(tri, gap).map((p) => p.map((v) => v.toFixed(2)).join(","));
    return { d: `M${d.join(" L")} Z`, t: (f.light - dim) / (bright - dim) };
  });
}

function outline(center, radius) {
  const flat = points.map(([x, y]) => [x, -y]);
  // Casca convexa (Jarvis) — a silhueta que segura as frestas.
  const hull = [];
  let at = flat.reduce((m, p) => (p[0] < m[0] ? p : m));
  do {
    hull.push(at);
    let next = flat[0];
    for (const p of flat) {
      const turn = (next[0] - at[0]) * (p[1] - at[1]) - (next[1] - at[1]) * (p[0] - at[0]);
      if (next === at || turn < 0) next = p;
    }
    at = next;
  } while (at !== hull[0]);
  return `M${hull.map((p) => p.map((v) => (center + v * radius).toFixed(2)).join(",")).join(" L")} Z`;
}

// ---------- cor ----------

const EMERALD = ["#0F5A42", "#17916A", "#27C08F", "#98F3D0"];
const EDGE = "#04150F";
function shade(t) {
  const x = Math.min(0.9999, t) * (EMERALD.length - 1);
  const [a, b] = [EMERALD[Math.floor(x)], EMERALD[Math.floor(x) + 1]];
  const channel = (hex, i) => parseInt(hex.slice(1 + 2 * i, 3 + 2 * i), 16);
  return `#${[0, 1, 2]
    .map((i) => Math.round(channel(a, i) + (channel(b, i) - channel(a, i)) * (x % 1)))
    .map((v) => v.toString(16).padStart(2, "0"))
    .join("")}`.toUpperCase();
}
const BG = { inner: "#1B4636", outer: "#08120E", cx: 54, cy: 40, r: 74 };

// ---------- saidas ----------

const GENERATED = "Gerado por apps/web/scripts/build-icons.mjs. Nao edite a mao.";

function svg({ radius, corner }) {
  const die = facets(54, radius, 0.6)
    .map(({ d, t }) => `  <path fill="${shade(t)}" d="${d}"/>`)
    .join("\n");
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="108" height="108">
  <!-- ${GENERATED} -->
  <defs>
    <radialGradient id="bg" cx="${BG.cx}" cy="${BG.cy}" r="${BG.r}" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="${BG.inner}"/>
      <stop offset="1" stop-color="${BG.outer}"/>
    </radialGradient>
  </defs>
  <rect width="108" height="108" rx="${corner}" fill="url(#bg)"/>
  <path fill="${EDGE}" d="${outline(54, radius + 0.6)}"/>
${die}
</svg>
`;
}

const vector = (size, note, body) => `<?xml version="1.0" encoding="utf-8"?>
<!-- ${note}
     ${GENERATED} -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="${size}dp"
    android:height="${size}dp"
    android:viewportWidth="${size}"
    android:viewportHeight="${size}"${body}
</vector>
`;
const path = (d, fill, alpha) => `
    <path
        android:fillColor="${fill}"${alpha === undefined ? "" : `\n        android:fillAlpha="${alpha}"`}
        android:pathData="${d}" />`;

// Uma cor so: a claridade vira transparencia. Piso alto (0.45) porque a
// barra de status do Android e pequena e a faceta escura sumiria.
const mono = (size, radius, gap) =>
  facets(size / 2, radius, gap)
    .map(({ d, t }) => path(d, "#FFFFFF", (0.45 + 0.55 * t).toFixed(2)))
    .join("");

writeFileSync(
  join(res, "ic_launcher_background.xml"),
  vector(
    108,
    "Fundo do adaptive icon: feltro escuro com brilho no alto.",
    `>
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr xmlns:aapt="http://schemas.android.com/aapt" name="android:fillColor">
            <gradient
                android:centerX="${BG.cx}"
                android:centerY="${BG.cy}"
                android:gradientRadius="${BG.r}"
                android:type="radial">
                <item android:color="${BG.inner}" android:offset="0" />
                <item android:color="${BG.outer}" android:offset="1" />
            </gradient>
        </aapt:attr>
    </path>`,
  ),
);
writeFileSync(
  join(res, "ic_launcher_foreground.xml"),
  vector(
    108,
    "d20 esmeralda dentro da zona segura (66dp de 108dp).",
    `>${path(outline(54, 30.6), EDGE)}${facets(54, 30, 0.6)
      .map(({ d, t }) => path(d, shade(t)))
      .join("")}`,
  ),
);
writeFileSync(
  join(res, "ic_launcher_monochrome.xml"),
  vector(108, "Icone tematico (Android 13+): o sistema pinta de uma cor so.", `>${mono(108, 30, 1)}`),
);
writeFileSync(
  join(res, "ic_d20.xml"),
  vector(
    24,
    "d20 de uma cor: bolha do overlay e notificacao.",
    `\n    android:tint="#FFFFFF">${mono(24, 11.4, 0.42)}`,
  ),
);

writeFileSync(
  join(res, "ic_logo.xml"),
  vector(
    40,
    "Marca no topo da tela de configuracoes.",
    `>${facets(20, 19, 0.3)
      .map(({ d, t }) => path(d, shade(t)))
      .join("")}`,
  ),
);

// Icones das rolagens salvas: a lista e uma so (src/macroIcons.json) e o
// Android recebe a copia como drawable (MacroLook.kt usa os mesmos ids).
for (const icon of JSON.parse(readFileSync(join(web, "src/macroIcons.json"), "utf8"))) {
  writeFileSync(
    join(res, `ic_macro_${icon.id}.xml`),
    vector(
      24,
      `Icone de rolagem salva: ${icon.label}.`,
      `\n    android:tint="#FFFFFF">${path(icon.path, "#FFFFFF")}`,
    ),
  );
}

writeFileSync(join(web, "public/favicon.svg"), svg({ radius: 41, corner: 24 }));
writeFileSync(
  join(web, "src/logoPath.ts"),
  `// ${GENERATED}\n/** Facetas do d20 numa caixa 24x24: [caminho, opacidade]. */
export const LOGO_FACETS: readonly (readonly [string, number])[] = [
${facets(12, 11.4, 0.4)
  .map(({ d, t }) => `  ["${d}", ${(0.45 + 0.55 * t).toFixed(2)}],`)
  .join("\n")}
];\n`,
);

const browser = await chromium.launch();
const page = await browser.newPage();
async function png(file, size, options) {
  await page.setViewportSize({ width: size, height: size });
  await page.setContent(
    `<style>body{margin:0}svg{display:block;width:${size}px;height:${size}px}</style>${svg(options)}`,
  );
  await page.screenshot({ path: join(web, file), omitBackground: true });
}
await png("public/icon-192.png", 192, { radius: 41, corner: 24 });
await png("public/icon-512.png", 512, { radius: 41, corner: 24 });
// Maskable: sangra ate a borda, dado dentro do circulo seguro de 80%.
await png("public/icon-512-maskable.png", 512, { radius: 34, corner: 0 });
await browser.close();
copyFileSync(join(web, "public/icon-512.png"), join(web, "../../infra/casaos/icon.png"));
console.log("icones gerados");
