# 13 — rolagens salvas (macros)

## Objetivo

Guardar uma rolagem com nome e repeti-la com um toque, na web e no botão
flutuante do Android, sem remontar pool nem preencher campo de novo.

## O que é uma rolagem salva

A **descrição** de uma rolagem, nunca o resultado nem uma conta. Quem rola é
o rules-engine, pelos mesmos caminhos do botão Rolar. Três formatos, os
mesmos que o compositor já sabe rolar:

| `kind` | Campos | Exemplo |
|---|---|---|
| `notation` | `notation` | `1d20+5` |
| `profile` | `system`, `inputs` | PbtA com modificador 2 |
| `overlay` | `system`, `notation`, `inputs` | roll_under: `1d100` contra 45 |

Mais dois campos opcionais, `icon` e `color`, guardados por id de listas
fechadas (`macroLook.ts` e `MacroLook.kt`; os desenhos moram em
`macroIcons.json` e viram drawable com `npm run build:icons`). Id
desconhecido é descartado e a rolagem fica.

O JSON é o mesmo em `apps/web/src/macros.ts` e `Macros.kt`. Mudou um, muda o
outro: `MacrosTest.kt` cola um texto da web, `macros.test.ts` cola um do
Android.

## Decisões

- **Tocar rola na hora, sem perguntar modificador.** Pergunta a cada clique
  é a queixa clássica das macros de VTT. Quem quer ajustar abre pra editar,
  que é o compositor já preenchido.
- **Rola com o sistema dela, sem trocar o ativo.** Uma lista só serve a mesa
  que mistura sistemas.
- **Do sistema ativo, o formulário acompanha.** O Forçar recalcula o pool a
  partir dos campos MAIS a última rolagem; com os campos de antes ele
  empurraria uma rolagem que não aconteceu.
- **Campos `push_*` nunca são salvos.** São escrituração da rolagem anterior.
- **Editar troca o sistema ativo**, porque o painel só sabe mostrar os campos
  dele.
- **Só o que rola é salvo.** A web rola em seco antes de guardar; o Android
  confere campo obrigatório. Notação inválida no Android aparece ao rolar.
- **Salvar do histórico só com a rolagem inteira.** O `RollResult` não traz os
  campos do sistema, então cada aparelho lembra, pelo `timestamp`, de que
  rolagem saiu cada resultado seu (`rollSources.ts`; no Android, na memória
  do serviço). Notação livre de outra pessoa também dá pra salvar. Rolagem de
  sistema de outra pessoa não: virar notação solta perderia o desfecho,
  parecendo certo. Rolagem forçada também não.
- **No Android, salvar do resultado e do histórico é um toque**, com o nome
  sugerido; "dar nome" vem depois. Pedir o nome antes abriria o teclado no
  meio da cena. Já salva? Avisa com que nome, sem duplicar.
- **Sem conta nem servidor.** As rolagens moram no aparelho. Pra levar de um
  lado pro outro: copiar e colar texto. Colar soma e pula as idênticas.
- Teto de 60 rolagens e 32 caracteres no nome.

## Onde fica

- **Web:** seção acima do painel de rolagem; marcador ao lado de cada Rolar.
  Reordenar (arrastando pela alça ou pelas setas), editar, apagar (dois
  cliques) e copiar/colar em "Organizar". Marcador em cada linha do histórico.
- **Android, botão flutuante:** quinta mini-bolha. Toque rola e fecha o
  cartão; segurar edita. O mesmo marcador ao lado do ROLAR no compositor.
  Marcador em cada linha do histórico. Organizar também arrasta.
- **Android, junto do resultado:** "de novo", "ajustar" (compositor
  preenchido com aquela rolagem) e "salvar". Janela própria por cima do palco
  (`ResultActionsWindow`): o palco cobre a tela e engole o toque enquanto há
  dado nela. A placa do resultado sobe pra dar lugar (`foot` na URL).
- **Android, configurações:** copiar e colar.

A repetição (primeira mini-bolha) passa a repetir a rolagem salva: rodar uma
é executar uma `LastRoll.Action`, não um caminho paralelo.

## Junto nesta fatia

- **A bolha volta pro lugar.** Abrir um cartão empurra a janela pra ele
  caber; antes a bolha recolhida ficava onde o cartão coube.
- **Gestos da bolha:** segurar abre as configurações; arrastar mostra um X
  embaixo, e soltar nele desliga o botão flutuante. No leque, "montar
  rolagem" deixou de ser uma engrenagem: ela abre o compositor.
- **Bandeja** (`QuickTray.kt`): um toque na bolha abre um cartão com a última
  rolagem e o que saiu, d4 a d100 a um toque (segurar leva pro compositor),
  as seis primeiras salvas e o caminho pro resto. Tocar fora fecha. A chave
  "Abrir em bandeja" nas configurações volta pro leque; os dois convivem até
  a escolha ser feita na mesa.
- **Campo opcional vazio é resposta** ("sem dificuldade, só contar"): ao rolar
  ou editar uma salva, só campo obrigatório ausente ganha o padrão do sistema.
- **Forçada não se salva:** o Service marca a rolagem (`Profile.forced`); só o
  Forbidden Lands deixa isso escrito nos campos.
- **Edição aberta termina** quando outra rolagem toma o formulário, senão
  "Atualizar" gravaria os valores de uma por cima da outra.
- **Palco sem sala:** mudar a aparência do dado com sala ativa remontava o
  palco como espectador, e cada rolagem caía duas vezes.
- **Leque em tela baixa:** com cinco mini-bolhas, o respiro aperta com o
  celular deitado.
- **Ícones gerados** por `npm run build:icons -w @rolai/web`: favicon, PWA,
  launcher, ícone temático, bolha, notificação e logo saem da mesma
  geometria. Antes eram portados à mão e o do launcher tinha faceta torta.

## Fora de escopo

- Nome da rolagem no histórico da sala: exige campo novo no `RollResult` e
  no modelo do backend.
- Pastas e rolagem em sequência (ataque e depois dano).
