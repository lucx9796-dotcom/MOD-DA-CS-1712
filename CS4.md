# Dinâmica CS4 — relíquias lendárias

NÃO foi compilado (mesmo aviso dos ports anteriores).

## Parte 1 (feita): base
- `cs4/Cs4Relics.java`: as 13 relíquias (sintaxe do /give, chave `custom_data.cs4_relic`, separada do `imdd_relic`). Ordem das linhas = ordem dos slots.
- `cs4/Cs4Menu.java`: `/relics` na CS4 abre GUI 9x2 (18 slots), título `CS` (negrito) + `»` cinza + ` Relíquia` #2e2e2e. Clique esquerdo/direito entrega uma cópia e o item fica na GUI.
- Indestrutível (qualquer item com `unbreakable`): `ItemEntityMixin` cancela todo dano (explosão, cacto, fogo, lava...) e tira o despawn. Relíquia CS4 que cai no void volta para o dono (ou jogador mais próximo).
- `DynamicState.hasRelics()` virou `hasImddRelics()` (só IMDD) e ganhou `isCs4()`.

## Parte 2 (feita): passivas — `cs4/Cs4Effects.java` (+ `ArmorHider`/`LivingEntityRendererMixin` no cliente)
Nível do pedido = amplificador-1. Efeitos normais (ícone/partículas). Números nas constantes do topo do arquivo.
- Batata do Bobo: Lentidão 5 em qualquer slot do inventário.
- Espada do Caçador: só na mão principal, Bad Omen 6 por 4s (renova enquanto segurar; não por cima de Raid/Trial Omen).
- Bota Lendária: equipada, após 15 ticks, Speed 5 por 5s em loop.
- Pena Lendária: em qualquer mão, após 13 ticks, Levitação 15 por 3s (`PENA_LOOP=true` renova enquanto segurar).
- Lampião Lendário: Invisibilidade 11. Ao pegar: armadura e itens das mãos somem na hora (só no cliente de quem vê; na 1ª pessoa fica normal; elytra, abóbora e cabeças ficam); 10 ticks depois o jogador some. Ao largar: armadura volta na hora, 10 ticks depois acaba o efeito.
- Ao parar de cumprir a condição o efeito dado pela relíquia é removido.

## Parte 3 (feita): ativas — `cs4/Cs4Abilities.java`
- Dragão Lendário: botão direito dispara a bola de bafo do Ender Dragon; no impacto fica uma nuvem (raio 3, crescendo até 7) por 10s; 6 de dano por segundo, sem ferir o dono. Cooldown 5s.
- Escudo Lendário: botão direito dispara a rajada do Warden (`RelicAbilities.sonicBoom`, 10 de dano). Em cooldown (10s) o escudo não levanta nem defende.
- Poção Lendária: botão direito lança uma lingering potion (mesma cor 15925418) de Cegueira 10s (800 ticks no item = 10s na nuvem). Cooldown 5s. A poção não é consumida. Criada por `/summon lingering_potion`.
- Tridente Lendário: ao causar dano (corpo a corpo ou arremessado) dá Fadiga de Mineração 2 por 10s.

## Parte 4 (feita): Capacete dos Gêmeos — `cs4/Cs4Twins.java` (+ Respiração Aquática em `Cs4Effects`)
- Equipado: Respiração Aquática 2 por 4s em loop.
- Dois jogadores com o capacete dividem a mesma vida (dano e cura de um são copiados para o outro a cada tick). Se um morre, o outro morre com a mesma causa (ignora totem).
- 3+ jogadores: pares por ordem de quem equipou (1º+2º, 3º+4º...); o ímpar espera. Pares formados não mudam quando entra mais gente. Se um tira o capacete, sai, ou fica em creativo/espectador, o elo se desfaz.
- Ao formar o par os dois ficam com a média das vidas. Avisos no chat ao formar/desfazer.

## Parte 5 (feita): Relógio e Bússola — `cs4/Cs4Players.java`
- Botão direito abre "Selecione um Jogador" (9 slots por linha, cresce até 54; desaparecidos só aparecem para op).
- Relógio: `cs4/Cs4Disguise.java` troca nome e skin (tab, chat, /tell, sugestões, report, nick). Clicar na própria cabeça desfaz; sair do servidor também.
- Bússola: ponteiro segue o alvo (atualiza a cada 10 ticks), distância na barra de ação, som de XP para quem está perto.
- Limitações: com o disfarce existem dois jogadores com o mesmo nome (/tell pode ir para qualquer um); servidor offline não tem skin para copiar.

## Parte 6 (feita): brilho da cabeça de dragão — `client/DragonGlint.java`
- Cópias antigas do Dragão não têm `item_model`: pegue outra em /relics.

## Indestrutibilidade
- Batata não pode ser comida, relíquias não viram bloco nem entram em receitas.
- Não coberto: dispensador disparando a Poção Lendária.

## Conquistas (aba "Relíquias")
- `data/imdd/advancement/reliquias/`: aba "Relíquias" (título amarelo #ffff00) com 13 conquistas, uma por relíquia lendária da CS4.
- Gatilho: `inventory_changed` com `custom_data` `cs4_relic:<id>` (ganha ao ter a relíquia no inventário). Quem já tem a relíquia ganha ao entrar/recarregar.
- Não compilado/testado: se o fundo da aba não aparecer, troque `background` no `root.json` (`minecraft:gui/advancements/backgrounds/...`).

## Void das relíquias — `relic/RelicVoid.java` (+ `ItemEntityMixin`)
- Vale para relíquias lendárias (CS4) e itens celestiais, só com a dinâmica CS4/Celestial/Lifesteal ativa.
- Item que cai no void (Y < mínimo - 16): quem JOGOU (Q) recebe de volta; se o dono MORREU, vai para quem o matou
  (quem deu o último golpe ou o empurrou para o void); morte sem jogador devolve ao dono. Sem ninguém: jogador mais próximo (antigo).
- Destino: inventário; cheio -> Ender Chest (aviso no chat); Ender Chest cheio -> cai aos pés. Marcas de "morto/matador" ficam só em memória.
- Nomes assumidos do 26.3: `LivingEntity#getKillCredit`, `ItemEntity#getOwner`, `ServerPlayer#getEnderChestInventory`, `SimpleContainer#addItem`.

## Bússola do item perdido — `relic/RelicTracker.java`
- Relíquia lendária/item celestial largado no chão por 1 hora (`DELAY_TICKS = 72000`): o último dono (quem jogou; em drop de morte, quem morreu) ganha a "Bússola do Item Perdido", que aponta até o item e se atualiza se ele se mover (a cada 2s).
- Dono offline: ganha quando voltar. Quando o item some (pegaram, void...), a bússola é removida do inventário do dono.
- O relógio de 1h fica em memória (reinicia se o servidor reiniciar); a bússola no inventário volta a ser acompanhada ao entrar.
- Nomes assumidos do 26.3: `ServerLevel#getEntity(UUID)`, `Level#hasChunkAt(BlockPos)`, `MinecraftServer#getTickCount`, `CompoundTag#getIntOr`.
