# Changelog

Todas as mudanças notáveis neste projeto estão documentadas aqui.
Formato segue [Keep a Changelog](https://keepachangelog.com/pt-BR/1.0.0/)
e o projeto adere a [Versionamento Semântico](https://semver.org/lang/pt-BR/).

## [Não lançado]

### Adicionado
- **Rolaí dentro de iframe**: outros sites e apps podem embutir a web, com ou
  sem sala (`docs/deployment.md`). A API segue bloqueada.

### Corrigido
- **Copiar link da sala** falhava calado quando o navegador recusava. Agora
  confirma, e se não der mostra o link.
- **Lista da sala** podia repetir ou esconder gente com o mesmo apelido.

## [1.6.0] — 2026-12-23

### Adicionado
- **Rolagens salvas** (`specs/13-rolagens-salvas.md`): dê nome a uma rolagem
  e repita com um toque. Vale pra notação livre e pra qualquer sistema com os
  campos preenchidos. Na web, seção acima do painel de rolagem; no Android,
  mini-bolha nova no botão flutuante e marcador ao lado do ROLAR. Copiar e
  colar leva a lista entre o navegador e o app. Cada uma pode ter ícone e cor,
  a ordem muda arrastando, e dá pra salvar direto de uma linha do histórico.
- **De novo, ajustar e salvar junto do resultado** no botão flutuante do
  Android.
- **Bandeja no Android**: um toque na bolha abre um cartão com a última
  rolagem, os dados de d4 a d100 e as salvas. Dá pra voltar ao leque de
  botões nas configurações.
- **Gestos na bolha do Android**: arrastar mostra um X embaixo pra desligar o
  botão flutuante; segurar abre as configurações.

### Alterado
- **Ícone novo** em todo lugar: d20 esmeralda calculado a partir da geometria
  do icosaedro (`npm run build:icons -w @rolai/web`). O do launcher tinha uma
  faceta torta e o ícone temático do Android 13+ era um hexágono chapado.
- **Montar rolagem** no leque do Android ganhou ícone de dado; a engrenagem
  sugeria configurações.
- **Configurações do Android redesenhadas**: um cartão por seção com o valor
  atual no cabeçalho, Sala no topo, os três dados como seletor de cor e a
  paleta inteira à vista (metade das cores ficava fora da tela).
- **Preferências na web**: a prévia dos dados virou o próprio seletor de cor, e
  no "Sobre" só a versão atual nasce aberta.

### Corrigido
- **App Android fechando sozinho** segundos depois de desligar o botão
  flutuante com um resultado ainda na tela.
- **Configurações do Android desfazendo o que a bolha fez**: trocar de sistema
  ou sair da sala pela bolha voltava atrás ao abrir a tela de configurações.
- **Endereço web do "Avançado"** no Android não ficava salvo.
- **Dado caindo duas vezes no Android** depois de mudar a aparência dele com
  uma sala aberta.
- **Seletor de regras cortado** nas Preferências da web em tela de celular.
- **Estilo errado no Android**: dizia "Esmeralda" com o dado de outra cor.
  Cor mudada à mão agora aparece como "Personalizado".
- **Cores perdidas no Android**: escolher um estilo e trocar de dado podia
  reaplicar o preset por cima das cores escolhidas à mão no outro dado.
- **Botão flutuante voltava pro lugar errado**: abrir e fechar um cartão com
  a bolha encostada na direita ou embaixo a deixava no meio da tela.

## [1.5.0] — 2026-08-21

### Adicionado
- **Painel Servidor** (`specs/11-status-do-servidor.md`): item novo no menu
  abrindo os agregados do `GET /stats` — salas ativas, jogadores e
  espectadores conectados agora, contadores desde o boot, uptime e limites
  de abuso atingidos. Atualiza a cada 20s, mas só com o modal aberto, aba
  visível e navegador online: `/stats` divide com a criação de sala o teto
  de 120 req/min por IP.
- **Aviso de expiração de sala** (`specs/12-aviso-de-expiracao-de-sala.md`)
  na tela de Sala (antes de entrar e junto do Exportar histórico) e na
  Ajuda. O prazo vem do servidor, não de texto escrito à mão: `POST /rooms`
  já devolvia `ttl_seconds` (era descartado) e o `GET /stats` passou a
  publicar `rooms.ttl_seconds`. Sem esse número — servidor fora do ar,
  protegido por token ou velho demais pro campo — a frase sai sem prazo, em
  vez de prometer "0 hora".
- **`rooms.ttl_seconds` no `GET /stats`**: é config, não contagem, e nada
  identificável.

### Corrigido
- **`rooms_with_someone` contava cada sala duas vezes**: admitir qualquer
  conexão cria a entrada da sala nos dois mapas de broadcast, e o gauge
  somava os tamanhos. O `finally` também só limpava o mapa do próprio
  papel, deixando um dict vazio pendurado por código de sala — era o que
  fazia o número voltar 1 com zero conexões abertas.
- **Painel Servidor não mente sobre o que está fazendo**: "Carregando…" só
  com busca em voo (aba em segundo plano suspende o polling de propósito), e
  timeout deixou de ser confundido com cancelamento — os dois chegam como
  `AbortError`, e tratar todo abort como "cancelei" prendia a tela em
  "carregando" pra sempre contra servidor que aceita e não responde.

## [1.4.0] — 2026-08-21

### Adicionado
- **Ocultar histórico daqui pra trás**: filtro local e desfazível, com
  "Mostrar tudo" sempre à mão. Some só da sua tela — o resto da mesa
  continua vendo tudo. O corte é guardado por código de sala, então um F5
  não desfaz o que a pessoa mandou esconder.
- **Limpar a sala**: apaga o histórico no servidor pra todo mundo, sem
  desfazer, com confirmação em dois cliques. Fora de sala, "Limpar
  histórico" apaga o local. Os dois nomes são parte do desenho: "limpar"
  que só esconde pra você era a armadilha a evitar.
- **`received_at` carimbado pelo servidor** em cada entrada do histórico
  (`specs/09-limpar-historico.md`). Convive com o `timestamp` do payload —
  um diz quando rolou no aparelho, o outro quando o relay recebeu — e é o
  que torna o corte estável e a hora exibida confiável.
- **Hora local em cada entrada do histórico**, no fuso de quem está
  olhando.
- **Export respeita o corte**: `GET /rooms/{code}/export?since=…`, com
  coluna `received_at` no CSV e no Markdown.
- **Ícones em 11 botões** que eram só texto: Ocultar, Mostrar tudo, Limpar,
  Rolar, Forçar, Puxar, Reembaralhar, Criar sala, Entrar, Trocar, Copiar
  link (e o pro OBS), Sair da sala e o Limpar do compositor.

### Corrigido
- **Erro de sala invisível**: o backend recusava um evento e a tela não
  dizia nada — o clique simplesmente não fazia efeito. `room.error` agora
  aparece no painel de histórico.
- **Fechar do modal** usava o caractere `✕` cru, contrariando a regra do
  próprio `Glyphs.tsx` (o glifo tipográfico desalinha dentro de botão
  redondo). Passou a usar `TimesIcon`.
- **Limpar em sala fora do ar** caía no ramo local e apagava um histórico
  local vazio, parecendo ter funcionado enquanto a mesa seguia intacta.
  Agora o botão desabilita e a guarda vale no hook.

### Segurança
- `history_clear` é barrado para espectador (mesmo caminho do
  `spectator_cannot_roll`), e consome ficha do token bucket por conexão como
  qualquer outra mensagem.

### Testes
- Backend 68 -> 76 (carimbo, entrada legada sem o campo, limpeza com duas
  pontas, espectador barrado, corte no export).
- Web 293 -> 315 (`room/hidden.ts`, corte por sala com persistência,
  `history_cleared` no reducer e no parser, e os botões no `App.test.tsx`).

## [1.3.0] — 2026-08-20

### Mudado
- **Fatiamento dos arquivos grandes** (sem mudança de comportamento):
  - Android: a leitura do resultado saiu da view e do service para
    `ResultFormat.kt` (JSON -> texto), `RichTextPlan.kt` (o que pintar,
    como dado puro) e `ResultSpans.kt` (aplica os spans). `OverlayPalette.kt`
    e `DieIconDrawable.kt` também saíram da `OverlayView`.
  - Backend: `rooms.py` (790 linhas) virou `room_store.py`, `room_deps.py`,
    `room_export.py` e `room_ws.py`, com o handshake do WebSocket extraído
    em `_admit()`.
  - Web: `styles.css` (2856 linhas) virou 13 arquivos em `src/styles/` —
    o CSS compilado saiu byte a byte idêntico; a sala do `App.tsx` virou o
    hook `useRoomSession`.
- **Catálogo de apresentação do Android agora é gerado**: rótulos de
  outcome, tons e famílias de sistema saem de `apps/web/src` para
  `OutcomeCatalog.kt` no `build:headless`. Eram tabelas copiadas à mão em
  Kotlin, cujo esquecimento não dava erro nenhum — só id cru na tela do
  overlay. O CI falha se o gerado divergir do commitado.
- **Profiles varridos do diretório**: `apps/web/src/profiles.ts` usa
  `import.meta.glob` em vez de 21 imports escritos à mão.
- `resolveSystemIndex` saiu da `SettingsActivity` para `SystemSpinner.kt`,
  como função pura — guardava a correção de um bug que já apareceu duas
  vezes e não tinha teste possível onde estava.

### Adicionado
- **Som de carta no Android**, nos dois sentidos: carta puxada no aparelho e
  carta que chega da sala. Não havia caminho nenhum — o Service não tocava
  nada em carta, `DiceSounds` só conhecia dado, e o palco roda com `sound=0`
  de propósito (áudio de WebView pede foco e abaixa a música da mesa).
- **Som de carta no modo stream/OBS**: `playCardDraw` só existia no App
  principal; o `StreamApp` animava em silêncio.

### Corrigido
- **Arrastar o seletor de cor derrubava quem mexeu para fora da sala**:
  `<input type="color">` dispara a cada movimento, cada mudança reabria o
  WebSocket (a aparência viaja no handshake), e 28 conexões em segundos
  estouravam o `ws_connect_limit_per_minute`. O 4429 resultante é tratado
  como recusa definitiva, então o cliente limpava o código da sala.
  Agora há debounce de 300 ms e a reconexão é ignorada quando a aparência
  não mudou de fato.
- **Palco de stream subia mudo e nunca mais tentava**: aba em segundo plano
  não carrega mídia (o caso de toda Browser Source do OBS), então o
  `canplaythrough` que a lib espera nunca chegava e a corrida de 2,5 s
  sempre perdia. O teto foi para 9 s, aba oculta não tenta (sobe mudo na
  hora em vez de travar) e o áudio entra sozinho quando a aba aparece.
- Trocar a cor dos dados dentro de uma sala reconectava mandando só o
  estilo do slot 1 no handshake — a mesa continuava vendo os dados 2 e 3 na
  cor antiga até o próximo join.
- **Android: servidor na rede local era impossível.** O
  `network_security_config` só liberava cleartext em loopback, então o campo
  "Servidor (avançado)" só funcionava via `adb reverse`. Build de debug
  passa a permitir; o release continua exigindo TLS.
- **Android: queda de sala sem motivo.** `RoomClient.onFailure` engolia o
  Throwable — só se via "conectando… / reconectando…" em loop. Agora loga
  tipo, mensagem e código HTTP.
- Backend deixa de estourar `Exception in ASGI application` quando o cliente
  fecha no meio do handshake e o snapshot sai para um socket morto.
- Toast de código curto era lido como recusa, mas a entrada nunca foi
  bloqueada — texto reescrito para dizer o que de fato acontece.
- Ferramentas de validação que estavam quebradas há tempos e ninguém sabia:
  a suíte instrumentada não compilava desde a 1.1.1, `OfflineStageTest`
  pedia `index.html/index.html` e o smoke de sala fim-a-fim comparava o
  roster com um formato que mudou quando o dado ganhou cor.

### Desempenho
- **three.js fora do chunk de entrada**: o palco 3D de cartas passou a ser
  import dinâmico. Entrada de 1,39 MB -> 915 KB (419 KB -> 293 KB gzip).

### Testes
- 18 casos de JVM cobrindo a formatação rica do overlay (`RichTextPlanTest`),
  que antes só dava para conferir olhando o celular.
- 17 casos cobrindo a sala como o App a usa (`useRoomSession`), incluindo os
  dois de regressão conferidos por mutação.
- 8 casos para `SystemSpinner`, a resolução de modo salvo que já quebrou
  duas vezes.

## [1.2.0] — 2026-08-20

### Adicionado
- **Vampiro / WOD5 — contagem de sucessos e destaque visual**:
  - `success_rule: ">=6"` nos campos `regular` e `hunger` de `wod5.yaml` —
    agora cada pool reporta quantos dados passaram (ex.: `regulares [10, 8, 3] = 2`).
  - Cálculo automático de par de 10s: cada par soma +2 sucessos de bônus,
    refletido tanto na avaliação contra dificuldade quanto no total exibido.
  - Headline mostra total de sucessos: `4 sucessos — crítico manchado
    (Dificuldade: 2)` ou simplesmente `2 sucessos` sem dificuldade.
  - **Chips com status visual** na web: dados ≥6 com borda verde luminosa,
    10 com borda dourada e glow, falhas (< 6) com opacidade reduzida, e
    1 na Fome com borda vermelha (bestial). Mesma lógica para Year Zero e
    Pool d6.
  - No overlay Android, números dentro de `[colchetes]` ficam coloridos
    (verde ≥6, dourado para 10) tanto no resultado principal quanto no
    histórico.
- **Layout hierárquico do resultado no overlay Android**:
  - Resultado dividido em **headline** (grande, colorida pelo tom do outcome)
    e **linha de detalhe** (menor, com pools nomeados e separados por `•`).
  - Parâmetros testados (Dificuldade, Limiar, etc.) em fonte menor e muted.
  - `formatDisplayLines` e `formatRichResult` com `SpannableStringBuilder`
    para cores de slot, negritos e tamanhos distintos.

### Corrigido
- **Dados 3D perdiam cores de slot na segunda rolagem**: ao trocar de modo
  (ex.: Vampiro → rolagem livre → Vampiro de novo) os dados saíam todos
  da mesma cor. A causa era o `diceBox.updateConfig` não reaplicando as
  customizações de slot corretamente.
- **Compositor limpa texto ao clicar botão de dado**: digitar `1[` e clicar
  em "d20" apagava o que já estava escrito. A lógica de inserção agora
  preserva e completa a notação de slot.
- **Resultado de multi-grupo sem total**: notações como `1[1d6] + 2[2d6]`
  não mostravam o grand total nem os totais individuais.
- **Headline cortada em resultados longos**: texto de outcome com mais de
  ~6 caracteres recebia overflow escondido.

## [1.1.1] — 2026-08-19

### Adicionado
- **Customização de 3 slots de dados** (web e Android): corpo, número e
  contorno independentes por slot (Primário, Secundário, Terciário).
- **Perfis Trophy** (Trophy Dark / Trophy Gold): claros vs escuros, ruína.
- **Família Year Zero Engine completa**: `yze` (genérico), `yze_fbl`
  (Forbidden Lands, 3 pools), `yze_alien` (Alien, base + estresse),
  `yze_wdu` (Vaesen/WDU, base + estresse). Empurrar rolagem (push) com
  `sucessos_anteriores` como modificador de contagem.
- **Logs ricos no overlay Android**: histórico com cores de slot, destaque
  de outcomes (verde/amarelo/vermelho), nomes de jogadores em negrito.
- **Abas de sistema no overlay**: seleção de modo de rolagem (Infaernum,
  Ironsworn, etc.) movida para a tela de Preferências do Android, em vez
  de abas dentro da caixa de rolagem.

### Corrigido
- Abas do Infaernum restauradas após refatoração.
- Tabs uniformes no overlay.
- Escala de prévia de dados corrigida.
- Tipos TypeScript no build de produção.
- Botão de limpar no overlay reposicionado para não competir com inputs.

## [1.1.0] — 2026-08-18

### Adicionado
- **Limite de concorrência** do uvicorn aumentado para 2048.

## [1.0.1] — 2026-08-17

### Corrigido
- Padrão de regex no overlay e fade de cartas no StreamApp.
- Histórico do overlay ordenado do mais recente pro mais antigo.
- Formatação de multi-grupo e cartas no overlay Android.
- `deck-engine` incluído no Dockerfile do web e no CI.
- Imports e variáveis não usadas removidas (build TS).

## [1.0.0] — 2026-08-16

### Adicionado
- **Cartas na notação do motor** (`Nc`, ex.: `2c`): valores 1–13 mapeados
  para Ás, 2–10, J, Q, K com naipes cíclicos (♠♥♣♦).
- **Sistema Firelights**: ação `{2d6+mod}` contra desafio de 2 cartas `{2c}`.
- **Renderização 3D separada**: dados físicos (dice-box) + cartas 3D
  (Three.js) coexistindo no mesmo palco.
- **Baralho completo** (`packages/deck-engine`): 52/54 cartas,
  embaralhamento determinístico, descarte e reembaralhamento.
- Botões de d2, d3, d66 e carta no compositor (web e overlay).
- Overlay Android reorganizado em 3 abas (Sistema / Dados / Baralho).
- Submenu colapsável de Qualidade e Desempenho no Android.
- Sons de carta (CC0, Kenney.nl).
- Documentação, README e arquitetura atualizados.
