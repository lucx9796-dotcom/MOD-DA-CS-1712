# ECLIPSE

Mod **Fabric** para Minecraft **26.3** (Java 25) com as dinâmicas do servidor (ECLIPSE, ex-Irmandade): relíquias, Dia do Expurgo e utilitários.

> ⚠️ **Status:** o código ainda **não foi compilado** (feito sem acesso ao jar do jogo). O primeiro `./gradlew build` pode apontar nomes a ajustar — veja a lista em [`PORT_26.3.md`](PORT_26.3.md) e [`DINAMICAS.md`](DINAMICAS.md).

## Dinâmicas

Na tela de escolha, IMDD e CS abrem a lista de temporadas (IMDD 1/2/4/5, CS 1/3/4/5 já têm regras; as demais ainda não). Comandos: `/dinamica imdd`, `/dinamica cs4`, `/dinamica cs3`...

O servidor roda **uma** dinâmica por mundo (`/dinamica`, só op) — ou **várias juntadas** com `/dinamica juntar`, ex.: `/dinamica juntar cs4 cs3`. Veja [`DINAMICAS.md`](DINAMICAS.md).

| Dinâmica | O que é |
|---|---|
| **IMDD** | Relíquias do IMDD, sorteio/entrega, Stomper/Warden/Dragão e Dia do Expurgo (`/expurgo`). |
| **CS4** | Relíquias **lendárias**: itens do próprio Minecraft com habilidades/encantamentos "roubados". Sem eventos. Detalhes em [`CS4.md`](CS4.md). |

Não dependem da dinâmica: `/hardcore`, `/pvp`, `/tab`, `/desaparecer`, `/spawn`, `/nick`.

`/nick` (só op): `/nick set <jogador> <nick>`, `/nick remove <jogador>`, `/nick random <jogador>`. Igual ao Relógio Lendário, mas com qualquer nome (a skin continua a do jogador). Fica salvo em `config/imdd/nicks.json` e volta ao reconectar.

## CS4 — Relíquias lendárias

`/relics` (só op) abre a GUI **CS» Relíquia** com 18 slots; clicar com o botão esquerdo ou direito entrega uma cópia e o item continua na GUI. Todas são indestrutíveis (`unbreakable`).

| Relíquia | Item | Habilidade | Status |
|---|---|---|---|
| Dragão Lendário | cabeça de dragão | botão direito: bafo de dragão | ✅ |
| Pena Lendária | pena | na mão (13 ticks): Levitação 15 por 3s | ✅ |
| Escudo Lendário | escudo | botão direito: rajada do Warden + cooldown de escudo desativado (10s, igual ao do machado; depois volta a funcionar) | ✅ |
| Lampião Lendário | lampião da alma | na mão: Invisibilidade 11 (armadura e itens somem) | ✅ |
| Batata do Bobo | batata venenosa | no inventário: Lentidão 5 | ✅ |
| Bota Lendária | botas de diamante | equipada (15 ticks): Speed 5 por 5s em loop | ✅ |
| Espada do Caçador | espada de ouro | na mão principal: Bad Omen 6 por 4s | ✅ |
| Poção Lendária | poção arremessável | botão direito: poção persistente de Cegueira 10s (cooldown 5s) | ✅ |
| Tridente Lendário | tridente | ao acertar: Fadiga de Mineração 2 por 10s | ✅ |
| Picareta Lendária | picareta de ferro | — (só o item, Eficiência 10) | ✅ |
| Capacete Lendário dos Gêmeos | capacete de tartaruga | dois jogadores com o capacete: golpe fatal em um atinge o outro, e só o totem salva (a vida é separada); Respiração Aquática 2 | ✅ |
| Relógio Lendário | relógio | GUI de jogadores: transforma-se no jogador escolhido | ✅ |
| Bússola Lendária | bússola | GUI de jogadores: rastreia o jogador escolhido | ✅ |

A cabeça de dragão brilha (na mão e na cabeça) por um renderizador próprio do mod.

## Compilar

Requisitos: **JDK 25**.

```bash
./gradlew build
```

O `.jar` sai em `build/libs/imdd-<versão>.jar`. Coloque em `mods/` junto com o [Fabric Loader](https://fabricmc.net/use/) (≥ 0.19.3) e o [Fabric API](https://modrinth.com/mod/fabric-api). O mod precisa estar **no servidor e no cliente** (telas, armadura invisível e corações do Hardcore são do lado do cliente).

Versões: ver [`gradle.properties`](gradle.properties) (Minecraft 26.3, Loader 0.19.5, Fabric API 0.165.0+26.3).

## GitHub Actions

`.github/workflows/main.yml` compila a cada push/PR e anexa o `.jar` como artefato. Para publicar um release, crie uma tag:

```bash
git tag v0.2.0 && git push origin v0.2.0
```

## Estrutura

```
src/main/java/br/com/irmandade/imdd/
├── cs4/        relíquias da dinâmica CS4 (registro, GUI, efeitos, habilidades)
├── relic/      relíquias do IMDD
├── expurgo/    Dia do Expurgo
├── dynamic/    escolha da dinâmica (/dinamica)
├── estruturas/ dinâmica de estruturas (áreas, /ally, /estruturas, anti-roubo)
├── hardcore/ pvp/ spawn/ tab/ vanish/   utilitários
├── mixin/ client/ net/                  mixins, cliente e pacotes
```

## Licença

Ainda não definida — adicione um arquivo `LICENSE` antes de tornar o repositório público (veja https://choosealicense.com).
