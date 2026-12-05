# Juego, bots, modalidades y tiempo real

[← README](../README.md)

## Motor de juego

Código: [`game/engine`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine).

- [`GameEngine.processAction`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/GameEngine.java) es el único camino para modificar una partida: toma un **lock en Redis por partida**, carga el último snapshot, valida el turno, aplica la acción, publica los eventos, guarda un snapshot y libera el lock.
- El `playerId` sale del JWT; el que venga en el cuerpo se ignora.
- Los estados son clases ([`SetupState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/SetupState.java), [`AwaitFirstPlayerChoiceState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/AwaitFirstPlayerChoiceState.java), [`DrawPhaseState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/DrawPhaseState.java), [`MainPhaseState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/MainPhaseState.java), [`AttackPhaseState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/AttackPhaseState.java), [`AwaitPrizeState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/AwaitPrizeState.java), [`EndPhaseState`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state/EndPhaseState.java)).
- El ataque es una **cadena de handlers** ([`AttackPipeline`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/pipeline/AttackPipeline.java)): validar, daño base, efectos del atacante, debilidad, resistencia, efectos del defensor, aplicar daño, efecto del ataque, banca, knockout.
- Los efectos de ataque son estrategias (`service/strategy`) cargadas desde la base; las cartas con reglas propias tienen su *handler* en `cards/xy1`.
- Servicios separados: [`DamageCalculator`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/DamageCalculator.java), [`StatusEffectManager`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/StatusEffectManager.java), [`KnockOutResolver`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/KnockOutResolver.java), [`VictoryConditionChecker`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/VictoryConditionChecker.java), [`EnergyRequirementValidator`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/EnergyRequirementValidator.java).
- [`RuleValidator`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/RuleValidator.java) y [`TurnManager`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/service/TurnManager.java) son fachadas con los nombres que pedía la consigna; el motor usa directamente los componentes en los que delegan.

### Preparación y reglas

- Mazo de 60 cartas, mano de 7, 6 cartas de premio, banca de hasta 5.
- Mulligan si no hay Pokémon Básico; el rival confirma la mano revelada.
- Moneda al aire: quien gana elige si empieza. En el primer turno no se ataca, no se roba ni se evoluciona.
- Una energía, un Partidario y una retirada por turno. Evolucionar exige un turno en juego; Mega Evolución, solo sobre un Pokémon-EX.
- Estados: envenenado, quemado, dormido, paralizado y confundido. La debilidad multiplica (×2 por defecto) y la resistencia resta.
- Se gana por tomar los premios, porque el rival se queda sin Pokémon o sin cartas para robar, o por rendición. Si los dos cumplen la misma cantidad de condiciones, hay **muerte súbita** con 1 premio.

![Tablero durante una partida](media/partida-turno.gif)

### Temporizador y abandono

- Cada turno tiene **90 s** visibles; hay además un margen de 120 s contra partidas trabadas.
- [`TurnTimeoutJob`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/jobs/TurnTimeoutJob.java) revisa cada 5 s, bajo un lock para que lo haga una sola instancia. Al vencer, termina el turno (o resuelve una elección pendiente).
- Tras **3 vencimientos seguidos** la partida se da por rendida. Una jugada real reinicia el contador.
- Una limpieza periódica retira partidas abandonadas en la preparación, y las salas sin usar expiran a los 10 minutos.

### Desconexión y reconexión

Al cerrarse el WebSocket de un jugador con partida activa se emite `PLAYER_DISCONNECTED` y corre una gracia de **90 s**. Pedir el estado de la partida (`GET /api/games/{id}/state`) cuenta como reconexión. Si no vuelve, pierde por abandono.

### Estados de una partida

```mermaid
stateDiagram-v2
    [*] --> Preparacion
    Preparacion --> EleccionPrimerJugador: ambos confirman
    EleccionPrimerJugador --> Robo: el ganador de la moneda elige
    Robo --> Principal
    Principal --> Ataque: DECLARE_ATTACK
    Principal --> FinDeTurno: END_TURN o tiempo vencido
    Ataque --> EsperaPremio: hubo knockout
    EsperaPremio --> FinDeTurno: TAKE_PRIZE
    Ataque --> FinDeTurno
    FinDeTurno --> Robo: turno del otro jugador
    Ataque --> Preparacion: muerte súbita
    Principal --> Terminada: CONCEDE
    EsperaPremio --> Terminada: último premio
    Robo --> Terminada: mazo vacío
    FinDeTurno --> Terminada: sin Pokémon
    Terminada --> [*]
```

Es una vista simplificada: no dibuja las elecciones intermedias (reemplazo del Activo, objetivos en la banca, búsqueda en el mazo).

## Bots

Código: [`game/engine/bot`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot). Cada dificultad es un usuario propio (`codemon_bot_easy`, `_medium`, `_hard`) con sus mazos. [`BotStrategyRouter`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/BotStrategyRouter.java) elige la estrategia según la partida, y [`BotTurnService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/BotTurnService.java) juega acción por acción, recargando el estado, con pausas aleatorias (1 a 2,8 s) para que se pueda seguir. El turno corre fuera del request del jugador (`CompletableFuture`); las decisiones obligadas que podrían trabar la partida se resuelven dentro del mismo lock.

Los bots usan las mismas acciones que una persona, validadas por el mismo motor.

| | EASY | MEDIUM | HARD |
|---|---|---|---|
| Orden de juego | prioridad fija: bajar Básicos, unir energía, atacar, terminar | misma prioridad, con candidatas filtradas | puntúa cada jugada legal ([`HardTacticalPlanner`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/HardTacticalPlanner.java)) |
| Energía | al Activo, sin mirar costos | solo si reduce lo que falta pagar de algún ataque | igual que MEDIUM, y además precarga la banca |
| Ataque | uno pagable al azar | prioriza el knockout; si no, el de más daño base | pondera daño, knockout, si es EX y si gana la partida |
| Reemplazo tras knockout | el primero disponible | el de más HP en la banca | puntaje |
| Cartas de Entrenador | no juega | no juega | búsqueda, curación, herramientas, estadio, interrupción y Partidario |
| Mazo | mazos iniciales | mazos iniciales | mazo armado a mano: Yveltal / Zoroark, tipo Oscuridad |

`HardTacticalPlanner` nunca inventa acciones: ordena las que ya generó la estrategia, así la legalidad queda en un solo lugar. Parte de sus puntajes están escritos para las cartas de ese mazo.

### Personalidades y chat

En cada partida PvE se sortea una de **siete personalidades**, independiente de la dificultad. No cambia cómo juega; cambia cómo habla. Hay un juego de frases por personalidad en español y en inglés (según el idioma configurado), y cada una tiene su tono: el que toma examen de programación mientras juega ("¿sabés qué es idempotencia?"), el que se sabe todo de memoria, el soberbio, el que siempre tiene tareas pendientes, el exigente, el ingeniero y el paciente.

[`BotChatService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/service/BotChatService.java) reacciona a eventos (bienvenida, inicio, ataque, knockout a favor o en contra, victoria, derrota) con una demora de 1 a 3 s. Cuando la persona escribe, clasifica el mensaje en amistoso, provocación, pregunta u otro, y contesta el 40 % de las veces, con un máximo de una respuesta cada 15 s.

<!-- TODO Facundo: los nombres de las personalidades parecen de personas reales. No los puse; agregalos solo con permiso. -->

<!-- GIF: bot-chat-y-dificultad.gif — elegir dificultad HARD, el bot juega un Entrenador y comenta en el chat (revisar el nombre que aparece) -->
*GIF pendiente.*

## Modalidades, matchmaking y progresión

| Modo | Cómo se arma | ELO | XP al ganar / perder |
|---|---|---|---|
| PvE | contra un bot, con dificultad | no | 30 / 15 |
| Sala privada | código de 6 caracteres; los dos marcan "listo" | no | 50 / 20 |
| Clasificatoria | cola por rating | sí | 100 / 40 |

- Perder por rendición, tiempo o desconexión no da XP base. Los knockouts suman aparte, con un tope de **1000 XP por día**.
- El nivel 1 → 2 cuesta 500 XP y cada nivel siguiente, 100 más.
- Las tres modalidades exigen un mazo propio y válido.

### Cola clasificatoria

[`MatchmakingService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/lobby/service/MatchmakingService.java):

- La cola es un sorted set de Redis con el rating como puntaje.
- Cada **3 s**, una sola instancia (lock) recorre la cola.
- La ventana de búsqueda empieza en **±100**, crece 50 cada 5 s y llega a **±300**.
- A los **300 s** sin rival, sale de la cola con `QUEUE_TIMEOUT`.
- Los avisos por WebSocket se envían **después del commit**, para que el cliente no consulte una partida que todavía no existe.

```mermaid
sequenceDiagram
    participant A as Jugador A
    participant B as Jugador B
    participant S as API
    participant R as Redis
    participant DB as PostgreSQL

    A->>S: suscripción STOMP a /user/queue/matchmaking
    A->>S: POST /api/matchmaking/queue (deckId)
    S->>DB: valida el mazo y guarda la entrada
    S->>R: ZADD cola (rating)
    B->>S: suscripción y POST /api/matchmaking/queue
    S->>R: ZADD cola (rating)
    loop cada 3 s, con lock
        S->>R: rango [rating - ventana, rating + ventana]
    end
    S->>DB: crea la partida QUEUE y marca las entradas
    S->>R: saca a los dos de la cola
    Note over S: después del commit
    S-->>A: MATCH_FOUND (partida, rival, rating)
    S-->>B: MATCH_FOUND (partida, rival, rating)
```

![Emparejamiento](media/clasificatoria.gif)

### ELO, ligas y cierre de partida

- Rating inicial **1000**, **K = 32**, fórmula estándar de expectativa ([`ProgressionCalculator`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/progression/ProgressionCalculator.java)). No baja de 0.
- Ligas: Bronce, Plata (1100), Oro (1250), Diamante (1450), Carmesí (1700), Iridiscente (2000).
- [`MatchClosureAdapter`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/persistence/MatchClosureAdapter.java) cierra la partida en una transacción con filas bloqueadas (`FOR UPDATE`) y es idempotente: si ya está terminada devuelve el resultado guardado. Registra la XP en una tabla de transacciones.
- El refresh del ranking corre en `afterCommit`. Antes corría dentro de la transacción, cuando los ratings nuevos todavía no se habían escrito.

![Resultado con el ELO nuevo](media/resultado-elo.png)

## Tiempo real

Endpoint `/ws` con SockJS y el *broker* simple de Spring; el front usa `@stomp/stompjs` y reconecta a los 5 s.

| Destino | Quién lo recibe | Para qué |
|---|---|---|
| `/topic/game/{id}` | los dos jugadores | eventos públicos: ataques, daño, turnos, monedas, fin |
| `/user/queue/game` | un jugador | lo privado (cartas robadas) y su `STATE_SYNC` |
| `/topic/game/{id}/chat` | los dos jugadores | chat de partida |
| `/user/queue/matchmaking` | un jugador | rival encontrado o tiempo agotado |
| `/topic/room/{código}` | miembros de la sala | cambios de la sala privada |
| `/user/queue/social` | un jugador | amigos, presencia, mensajes |

**Seguridad.** El `CONNECT` exige un JWT válido y que no esté en la lista negra. Un interceptor autoriza cada `SUBSCRIBE` a `/topic/game/…` y `/topic/room/…`: sin eso, cualquier usuario autenticado podría mirar una partida ajena. Una partida inexistente y una ajena responden igual, para no permitir enumerarlas. `GET /state` aplica la misma regla y devuelve una vista filtrada para quien pregunta.

**Respuesta inmediata en la interfaz.** El front anticipa algunas jugadas ([`OptimisticGameStore`](../FE/src/app/features/game/services/optimistic-game-store.service.ts)) y las etiqueta con un `txId`. El servidor lo devuelve en el `STATE_SYNC`, o responde `ACTION_REJECTED` y la anticipación se deshace. Si no llega nada a tiempo, se cancela y se vuelve a pedir el estado. Mientras el socket está caído, consulta el estado cada 2 s.

**Chat.** Mensajes de hasta 200 caracteres, saneados, uno por segundo, solo entre los jugadores y de solo lectura al terminar.

**Amigos y presencia.** Solicitudes, mensajes directos con marca de leído y estado de cada amigo (incluido "en partida" y en qué modo). El front manda *heartbeats* a [`PresenceWsController`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/friends/controller/PresenceWsController.java); la presencia que ven los amigos vence a los 90 s, y aparte se lleva el estado activo, ausente o en partida para las métricas. Los eventos sociales se propagan por pub/sub de Redis.

## Documentación del equipo relacionada

[Protocolo WebSocket](05-referencia-tecnica/PROTOCOLO_WEBSOCKET.md) · [Motor de juego](05-referencia-tecnica/GAME_ENGINE_DETALLES.md) · [Reglas](06-reglas-juego/REGLAS_INDEX.md)
