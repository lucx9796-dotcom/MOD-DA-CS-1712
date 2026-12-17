# Port para Minecraft 26.3

Feito sobre o port 26.2. NÃO foi compilado (sem rede/jar do jogo no ambiente do port): o primeiro `./gradlew build` pode apontar nomes a ajustar.

## Build
- JDK 25. Gradle 9.6.0 (wrapper), Loom `net.fabricmc.fabric-loom` 1.17-SNAPSHOT.
- minecraft 26.3, Fabric Loader 0.19.5, Fabric API 0.165.0+26.3.
- fabric.mod.json: minecraft `~26.3`.

## Mudanças 26.2 -> 26.3 (primer do NeoForge)
- `GameRenderer#displayItemActivation` -> `LocalPlayer#displayItemActivation`: o mixin do totem (GameRendererMixin) agora mira `LocalPlayer`.
  Se a assinatura nova não receber mais um `ItemStack`, o mixin é ignorado em silêncio (require = 0) e o totem só não mostra a relíquia.
- `LivingEntity#drop(ItemStack, boolean)` agora exige um `Prediction` (enum novo); troquei por `ItemDrops.drop` (cria o `ItemEntity` direto).
- `LivingEntity#randomTeleport` ganhou um parâmetro (TagKey ou Predicate de BlockState inválido); a Relíquia do Dragão passa `s -> !s.getFluidState().isEmpty()` (não cai em líquido).
- O projeto não usa teclas, `KeyEvent`, `InputConstants`, loot tables nem `PoseStack`: a troca GLFW -> SDL, as loot tables reloadable e o `mulPose` não afetam.
- Receita (`data/imdd/recipe/bizonho_axe.json`): receitas agora são registro reloadable, mas o JSON continua igual.

## ATENÇÃO — conferir no primeiro teste
1. **Lua do Expurgo** (`SkyRenderingMixin`): `SkyRenderer#renderSkyDisc` virou `render` e vários métodos ficaram privados; o nome `renderMoon` continua assumido.
2. **Armadura invisível**: `AvatarRenderer.extractRenderState` (o `EntityRenderDispatcher#getPlayerRenderer` virou `getRenderer`).
3. Marca d'água do F3 (`mc.gui.hud.getDebugOverlay()`) e `DebugScreenEntryList` continuam como no 26.2.
4. Magma Congelado: translúcido pelo `force_translucent` do modelo; o 26.3 tem transparência nova (OIT) opcional.
5. Só li o início do primer 26.2 -> 26.3 (as listas de mudanças de `world`/`server` ficaram de fora).

## Relíquia do Deus da Guerra (nova)
- `RelicRegistry`: linha `deus_da_guerra` (peitoral de netherite, protection/fire/blast/projectile 5 + thorns 5). NÃO entra no sorteio de jogador novo (está em `RelicDelivery.EXCLUDED`).
- `relic/WarGod.java`: ao VESTIR o peitoral, guarda capacete/calça/botas e coloca netherite com os melhores encantamentos; dá Força II e Velocidade II. Tirou o peitoral ou morreu: a armadura original volta.
- Armadura guardada fica em `config/imdd/war_god_saved.json` (sobrevive a reinício). As peças da guerra são travadas no corpo e somem se saírem do slot.
- Encantamentos e níveis dos efeitos: constantes no topo do `WarGod.java`.
- Força/Velocidade são buscadas por reflexão (`STRENGTH`/`DAMAGE_BOOST`, `SPEED`/`MOVEMENT_SPEED`) porque o nome mudou entre versões.

## Stomper nos Cofres Sinistros (pity + exibição)
- `relic/StomperVault.java`: quem abre 100 Cofres Sinistros leva o Stomper (100%) na 101ª abertura. Só depois de `/relics liberar stomper`. Ao sair: entregue, contador do ganhador zera, bloqueada de novo. Contagem em `config/imdd/stomper_vault_counts.json`.
- Quando o prêmio é a clava, ela aparece GIRANDO no cofre: depois que os itens normais param de sair (30 ticks sem item novo) o mod define `shared_data.display_item` do vault por `/data modify block` (40 ticks), e só então ejeta o item com o som do cofre; depois remove o display. Assume a chave `shared_data.display_item` do bloco vault e `execute in minecraft:overworld` (Câmaras de Provação só existem no overworld).
- Detecta os itens ejetados pelo cofre (sem mexer em loot table). Assume `BlockStateProperties.OMINOUS`, `Blocks.VAULT`. Constantes: `OPENINGS_NEEDED`, `GAP_TICKS`, `SHOW_TICKS`.

## Warden com pity
- `relic/WardenRelic.java`: quem mata 10 Wardens leva a Relíquia do Warden (100%) no 11º, direto no inventário (cai no chão se cheio). Só depois de `/relics liberar warden`; ao sair, entregue + contador zera + bloqueada de novo. `config/imdd/warden_kill_counts.json`. Usa `ServerLivingEntityEvents.AFTER_DEATH` e `EntityTypes.WARDEN`.
- `relic/PityStore.java`: contador por jogador salvo em JSON (usado pelo Warden).

## Relíquia do Ímpeto (lança)
- `RelicRegistry`: `impeto` = `netherite_spear` (antes "Relíquia da Lança"); NÃO entra no sorteio (`EXCLUDED`).
- `relic/SpearRelic.java`: botão direito = impulso do Lunge IV (som `item.spear.lunge_3`), sem gastar fome. Sem arremesso (removido, junto com o `SwingMixin`).
- Item com `sharpness:7, looting:4, lunge:4`, escondidos (`hidden_components:[unbreakable,enchantments]`). O Lunge de vanilla (jab) cobra fome: enquanto a relíquia está na mão, `freezeHunger` impede a fome/saturação de cair. Som do impulso por `/playsound`. Força: `LUNGE_HORIZONTAL`.
- A exaustão (campo `exhaustionLevel` do FoodData, por reflexão) também é travada: o Lunge de vanilla cobra fome por exaustão.
- Assume `FoodData#getFoodLevel/setFoodLevel/getSaturationLevel/setSaturation`.
- Deus da Guerra: o encantamento da calça é `swift_sneak` (não `swift_sneaking`); se algum encantamento falhar, a peça cai só nas proteções.

## Relíquias únicas (Stomper e Warden) e reset no liberar
- `relic/UniqueRelics.java`: só uma cópia válida por vez. Cada cópia nova (prêmio ou clique no menu `/relics`) ganha `imdd_serial` novo no custom_data; cópias com outro número (ou sem) são apagadas do inventário, baú do fim, cursor e chão. Lista em `UNIQUE` (stomper, warden). Salvo em `config/imdd/unique_relics.json`.
- `/relics liberar <id>`: invalida a cópia atual (se única) e zera os contadores de todos (Warden: mortes; Stomper: aberturas de cofre). Por isso quem passou de 100/10 antes da liberação NÃO leva mais direto.
- `RelicRegistry.copyOf` carimba; `RelicRegistry.template` não (usado só para exibir).
- Pegar uma relíquia única no menu `/relics` também invalida a cópia anterior.

## Hardcore por jogador (novo)
- `/hardcore add <jogador|@a>` (uma pessoa ou várias), `/hardcore todos`, `/hardcore remover <jogador|todos>`, `/hardcore lista` (só op).
- `hardcore/HardcoreState.java`: lista salva em `config/imdd/hardcore.json`; anúncio igual ao do Expurgo (título "❤ Modo Hardcore ❤" + subtítulo + raio visual); ao morrer vira espectador (inclusive após relogar); `remover` devolve o jogador ao survival.
- Corações: `HardcorePayload` -> `ImddClient.hardcoreActive()` -> `mixin/client/HardcoreHeartsMixin` (ClientLevel$ClientLevelData#isHardcore). NÃO compilado: se o nome do alvo mudou no 26.3, o mixin é ignorado (require = 0) e só os corações não mudam.
- Gatilho: relíquia (qualquer `RelicRegistry.isRelic`) que cai no void do The End (y < minY-16) é destruída (`ItemEntityMixin` -> `HardcoreState.onRelicVoid`) e coloca no Hardcore quem a largou (`ItemEntity#getOwner`, ou o jogador mais próximo se não houver dono). `/hardcore void on|off` e `/hardcore voidalvo jogador|todos` (config em hardcore.json).
- `mixin/client/GuiHeartsMixin`: reserva dos corações (boolean `hardcore` de `Gui#extractHeart`/`renderHeart`); nome assumido, require = 0.
- `hardcore/RelicPurge.java`: quando o gatilho do void dispara, apaga TODAS as relíquias (`custom_data.imdd_relic`) do inventário (inclui armadura/mão secundária), baú do fim e cursor de quem está online; de quem está offline edita `playerdata/<uuid>.dat` (`LevelResource.PLAYER_DATA_DIR`, listas `Inventory` e `EnderItems`). Todo arquivo encontrado fica pendente em `config/imdd/relic_purge_pending.json` e é limpo de novo ao entrar (rede de segurança). NÃO mexe em relíquias dentro de baús/shulkers/mochilas nem no chão.
- Todos no Hardcore: `voidAlvo` agora é `todos` por padrão (relíquia no void do End coloca TODOS). `HardcoreState.addEveryone` liga o modo global (`everyone` em hardcore.json): vale para online, offline e quem entrar depois; `/hardcore remover <jogador>` abre uma exceção (`exempt`); `/hardcore remover todos` desliga o modo global. `/hardcore todos` também usa o modo global.

## /spawn, /spawnold e /player spawn set (novo)
- `spawn/SpawnState.java` + `spawn/SpawnCommand.java`; estado em `config/imdd/spawn.json`.
- `/spawn`: teleporta ao spawn do mundo e gasta 1 spawn do jogador (padrão: 1). Sem spawns: recusa.
- `/spawnold`: teleporta para `0 ~ 0` (X=0, Z=0, mantém o Y e a dimensão); contagem própria, padrão 1 uso por jogador.
- `/player spawn set <jogador|@a> <0-1000>` e `/player spawnold set <jogador|@a> <0-1000>` (op); `get <jogador>` mostra.
- Aviso na tela (título + chat) na 1ª entrada de cada jogador depois que o recurso foi adicionado.
- Spawn do mundo lido por reflexão (`getRespawnData`/`getSharedSpawnPos`). NÃO compilado.

## Re-sorteio de relíquias no próximo Dia do Expurgo (novo)
- Relíquia destruída no void do End (`HardcoreState.onRelicVoid`): além de apagar todas, marca `rerollPending` (em `relics_delivery.json`). Enquanto pendente, NENHUMA relíquia é entregue (jogador novo não recebe).
- Quando um Dia do Expurgo COMEÇA (`Expurgo.onNetherStarBurned`, só se não estava ativo): `RelicDelivery.onExpurgoStart` limpa os donos (`DELIVERED`) e sorteia 1 relíquia para todos (online recebem na hora no baú do fim; offline entram em `rerollQueue` e recebem ao entrar; OPs não recebem). Se houver mais jogadores que relíquias no sorteio, o resto fica sem.

## Expurgo: 1 ativação por pessoa (novo)
- Quem queima a nether star (dono do item; sem dono, o jogador mais próximo em 16 blocos) vai para a lista `activators` em `config/imdd/expurgo.json`. Quem já está na lista não ativa nem estende de novo: a estrela queima, o jogador recebe um aviso e nada acontece. Sem ninguém identificado, a trava não vale.
- `/expurgo player list` mostra a lista; `/expurgo player add <jogador>` (online) coloca na lista; `/expurgo player remove <jogador>` (pelo nome, mesmo offline) libera a pessoa para ativar de novo.
- `Expurgo.onNetherStarBurned` ganhou o parâmetro `ServerPlayer who` (chamado só pelo `ItemEntityMixin`). NÃO compilado.
