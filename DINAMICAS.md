# Dinâmicas (/dinamica)

NÃO foi compilado (mesmo aviso dos ports anteriores). Nomes assumidos do 26.3, se algum falhar no primeiro build:
`ServerGamePacketListenerImpl#disconnect(Component)`, `Commands#sendCommands(ServerPlayer)`, `PayloadTypeRegistry.serverboundPlay()`,
`ImageWidget.texture(w, h, Identifier, texW, texH)`, `StringWidget#setColor`, `Button.Builder#bounds`, `Screen#shouldCloseOnEsc`,
`LevelResource.ROOT`, `MinecraftServer#isDedicatedServer`.

## Dinâmicas
- **imdd**: relíquias, sorteio/entrega, Stomper/Warden/Dragão **e** Dia do Expurgo (`/relics`, `/expurgo`).
- **cs4**: relíquias lendárias PRÓPRIAS (itens do Minecraft com habilidades "roubadas"), sem eventos. Pacote `cs4/`.
  As relíquias do IMDD ficam inativas (sem entrega, sorteio, Stomper/Warden, habilidades). `/relics` abre a GUI "CS» Relíquia" (18 slots).
  `/expurgo` e os subcomandos `/relics entregues|sortear|liberar` só existem no IMDD. Veja CS4.md.
- **lifesteal** (Eclipse Life-Steal): `/relics` abre a GUI "ECS» Relíquia" (18 slots, ECS em #a12eff) com os itens celestiais e suas habilidades, igual à Itens Celestial, mas sem o Dia do Caus.
- **effects** (Eclipse Effects SMP): matar um jogador dá um efeito **positivo permanente** (sorteado; com todos já ganhos, um sobe de nível);
  morrer, por qualquer causa, dá um efeito **negativo permanente** (idem). A **única** forma de tirar um negativo é matar outro jogador
  (cada kill tira um, sorteado). Os efeitos são infinitos e voltam ao renascer, ao entrar e a cada 5s (leite não resolve).
  Positivos: Velocidade, Força, Resistência, Pressa, Regeneração, Super Pulo, Vida Extra, Res. ao Fogo, Visão Noturna, Respiração Aquática, Sorte.
  Negativos: Lentidão, Fraqueza, Fadiga, Fome, Azar. `/efeitos lista <jogador>` e `/efeitos resetar <jogador>` (op). Estado em `config/imdd/effects_smp.json`.
- **hardcore** (Eclipse Hardcore): morrer para o Minecraft = renasce normal. Morrer para um **jogador** custa 1 vida (padrão: 1).
  Sem vidas: a **cabeça** do jogador cai no chão (brilha, não some nem queima) e ele vira espectador. Para voltar ao survival, alguém precisa
  **colocar a cabeça no chão** (botão direito num bloco com a cabeça na mão): o dono renasce ali (offline: ao entrar).
  - `/hardcore vida <jogador>` mostra as vidas; `/hardcore vida <jogador> <quantidade>` soma vidas (negativo tira; mínimo 1).
  - `/hardcore reviver <jogador>` revive quem está eliminado (na posição dele); `/hardcore cabeca <jogador>` dá uma cabeça nova (se a original se perdeu).
  - Nesta temporada o `/hardcore add|todos` antigo fica sem efeito na morte (valem só as regras acima). Estado em `config/imdd/hardcore_season.json`.
  - Sair da temporada devolve todos os eliminados ao survival.
- **estruturas**: proteção das estruturas das duplas contra invasão e roubo (pacote `estruturas/`).
  Escolha na tela (Eclipse > Estruturas) ou `/dinamica estruturas`; para somar às outras: `/dinamica juntar cs4 estruturas`.
  - Cada estrutura é um cubo (centro = onde o OP estava ao criar, raio padrão 30; vai de 5 a 250). Quem não é da dupla, aliado nem OP
    é "espirrado" para fora; se o empurrão não bastar (elytra, voo), é teleportado para a borda.
  - O que é tirado de um container da estrutura por quem não é dono sai do ladrão e vai para o inventário do dono
    (cheio: cai no chão; os dois offline: cai ao lado do container). Aliados entram, mas também não podem pegar itens.
    Quebrar container de estrutura alheia também é bloqueado.
  - Combate: golpe entre jogadores marca 15s de combate. Quem foge para a própria estrutura não tranca o caçador: ele entra e recebe Speed I.
  - `/ally add <jogador>` | `/ally remove <nome>` | `/ally lista`: quem pode entrar na sua estrutura.
  - `/estruturas set <jogador1> <jogador2> [raio]` e `/estruturas remover <nome>` (só OP); `/estruturalista` (todos; só OP vê as coordenadas).
  - Estado em `config/imdd/estruturas.json`. Não compilado: nomes assumidos do 26.3 `Heightmap.Types.MOTION_BLOCKING`,
    `Level#getHeight`, `ItemStack#copyWithCount`, `Player#containerMenu/inventoryMenu`.
- `/clava remover | liberar | status` (op, vale em qualquer dinâmica): remove a Clava e o Núcleo Pesado de vez — apaga dos jogadores
  (inventário, baú do fim, cursor; offline pelo arquivo), apaga os itens no chão, impede que voltem (drops, cofres, criativo) e tira
  o Núcleo Pesado das receitas (a Clava não é mais fabricada). Apaga a conquista "Over-Overkill" (`ClavaState.ADVANCEMENTS`).
  Fica ligado até `/clava liberar` (que não devolve o que foi apagado). Não mexe em blocos de Núcleo Pesado já colocados nem em itens dentro de baús do mundo.
- Não mudam com a dinâmica: `/hardcore`, `/pvp`, `/tab`, `/desaparecer`, `/spawn`.

## Comandos (só op)
- `/dinamica` abre a tela (ou mostra a atual); `/dinamica status`; `/dinamica imdd`; `/dinamica cs4` (ou `cs`).
- **`/dinamica juntar <a> <b> [...]`**: junta 2 ou mais dinâmicas numa nova, com as regras de todas ao mesmo tempo.
  Ex.: `/dinamica juntar cs4 cs3` (relíquias lendárias + bandeira/netherite da CS 3). Aceita o tab para completar os ids.
- Trocar IMDD -> CS4 encerra o Dia do Expurgo se estiver ativo. As relíquias NÃO são apagadas na troca.
- `/relics sortear` (novo): apaga as relíquias de todos e faz novo sorteio no baú do fim (offline recebem ao entrar).
  Útil na CS4: se uma relíquia cair no void do End (Hardcore + relíquias destruídas), no IMDD o re-sorteio vem no próximo
  Expurgo; na CS4 não há Expurgo, então o admin usa este comando.

## Juntar dinâmicas
- `/dinamica juntar cs4 cs3` **substitui** o que estava ativo pela soma das listadas (a ordem não importa; repetida conta uma vez; mínimo 2).
  Para separar, escolha uma só: `/dinamica cs4` (ou clique numa temporada na tela). `/dinamica status` mostra "CS 4 + CS 3 (juntadas)".
- Salvo em `imdd_dynamic.json` como `"dynamic": "cs4+cs3"` (arquivo antigo com um id só continua funcionando).
- Ao juntar, quem já estava ativa não reinicia (ex.: o prazo de 24h da bandeira da CS 3 só recomeça se a CS 3 *entrar* agora).
  Ao tirar o IMDD da soma, o Dia do Expurgo é encerrado (como na troca normal).
- Conflitos tratados:
  - **IMDD + CS4**: `/relics` abre a GUI da CS4; use `/relics imdd` para a do IMDD (e `/relics cs4` para a da CS4).
  - **CS3 + CS5**: armadura de netherite fica bloqueada se *qualquer* regra bloquear (bandeira vencida ou renegado).
- IMDD 1 e IMDD 4 não têm regras próprias: juntar com eles não muda nada.

## Mundo novo
- Estado em `<mundo>/imdd_dynamic.json` (por mundo, não em config/).
- Sem dinâmica escolhida: quem não é op leva kick ao entrar; o ADM vê a tela "Dinamicas" (não fecha com ESC até escolher;
  é reaberta a cada 2s). Sem o mod no cliente do ADM, ele recebe a dica de `/dinamica` no chat. Sem dinâmica, relíquias ficam inativas.
- Mundo que já tinha jogadores (playerdata) antes desta função assume **imdd**.

## Código
`DynamicState.hasImddRelics()` guarda as relíquias do IMDD; `isCs4()` as da CS4; `isImdd()` o Expurgo. Todos valem para a dinâmica sozinha **ou** juntada (`is(id)` = está no conjunto ativo; `isOnly(id)` = é a única).
Arquivos: `dynamic/DynamicState.java`, `dynamic/DynamicCommand.java`, `net/Dynamic*Payload.java`, `client/DynamicScreen.java`,
`assets/imdd/textures/logo/eclipse.png`. Nova dinâmica: id em `DynamicState.ALL` (+ nome em `labelOne`) + botão em `DynamicScreen`; já pode ser usada em `/dinamica juntar`.

## Temporadas (NÃO compilado)
| Botão | id (`/dinamica <id>`) | Regra |
|---|---|---|
| IMDD 1 / IMDD 4 | imdd1 / imdd4 | servidor comum |
| IMDD 2 | imdd2 | Life Steal: morte por jogador = -1 coração (mínimo 1), quem matou +1 (máximo 20) |
| IMDD 5.1 / 5.2 | imdd | relíquias + Expurgo |
| CS 1 | cs1 | papel entregue automaticamente a quem entra; `/farms sortear` refaz, `/farms lista` |
| CS 3 | cs3 | bandeira no inventário a cada 24h (tempo real) ou netherite bloqueada; `/bandeira`, `/bandeira lista`, `/bandeira dar <jogador>` |
| CS 4 | cs (salvo como cs4) | itens lendários |
| CS 5 | cs5 | `/totens`, `/dupla <j1> <j2>`, `/dupla limpar`, `/totens sortear`, `/renegar <jogador>`, `/perdoar <jogador>` |

IMDD 3, CS 2, Cosmo, Guardians e Eclipse: botões criados, sem regras ainda. Código em `season/`.
