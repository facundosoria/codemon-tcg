# Codemon TCG

Juego de cartas coleccionables online, con partidas en tiempo real y todas las reglas validadas en el servidor.

![Partida contra el bot: el jugador baja un Pokémon a la Banca, asigna energía y ataca; el relato calcula el daño, el rival queda KO y contraataca](docs/media/jugabilidad.gif)

[**Ver todos los GIFs**](docs/galeria.md)

![Java 21](https://img.shields.io/badge/Java-21-3b4252)
![Spring Boot 3.3](https://img.shields.io/badge/Spring%20Boot-3.3-3b4252)
![Angular 21](https://img.shields.io/badge/Angular-21-3b4252)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-3b4252)
![Redis 7](https://img.shields.io/badge/Redis-7-3b4252)
![Docker Compose](https://img.shields.io/badge/Docker-Compose-3b4252)

> **In short:** a real-time online trading card game, built by a student team (UTN FRC, Argentina, 2026).
> Java 21 / Spring Boot API with a server-side rules engine, STOMP over WebSocket, ELO matchmaking and PvE bots; Angular front end.
> JWT with a single active session and e-mail 2FA, Google login, Mercado Pago sandbox, PostgreSQL, Redis and MinIO.
> Ships as a Docker Compose stack with Prometheus, Grafana and Tempo. The documentation below is in Spanish.

> [!NOTE]
> Proyecto académico hecho por fans para **Programación III (UTN Facultad Regional Córdoba, 2026)**. Es un trabajo de equipo, sin fines comerciales ni relación con Nintendo, Game Freak o The Pokémon Company. Las marcas, los nombres y las ilustraciones de las cartas pertenecen a sus dueños.

## Índice

- [Funciones](#funciones)
- [El juego en imágenes](#el-juego-en-imágenes)
- [Arquitectura](#arquitectura)
- [Ingeniería](#ingeniería)
- [Decisiones técnicas](#decisiones-técnicas)
- [Observabilidad](#observabilidad)
- [API](#api)
- [Calidad](#calidad)
- [Cómo levantarlo](#cómo-levantarlo)
- [Limitaciones conocidas](#limitaciones-conocidas)
- [Mi rol](#mi-rol)
- [Documentación](#documentación)
- [Equipo y créditos](#equipo-y-créditos)

## Funciones

| Función | Qué incluye | Detalle |
|---|---|---|
| Modos de juego | Contra un bot (3 dificultades), sala privada con código de 6 caracteres y cola clasificatoria | [Modalidades](docs/juego-y-bots.md#modalidades-matchmaking-y-progresión) |
| Partida en tiempo real | Motor de reglas en el servidor, temporizador de turno, reconexión y chat | [Motor de juego](docs/juego-y-bots.md#motor-de-juego) |
| Clasificatoria | ELO, seis ligas, experiencia, niveles y tabla de posiciones | [ELO y ligas](docs/juego-y-bots.md#elo-ligas-y-cierre-de-partida) |
| Colección y mazos | 146 cartas del set XY1, constructor con validación y tres mazos iniciales | [Colección y mazos](docs/pagos.md#colección-y-mazos) |
| Tienda | Sobres comprados con la moneda del juego; monedas con Mercado Pago (sandbox) | [Tienda y pagos](docs/pagos.md) |
| Cuentas | Verificación por correo, 2FA ante una IP nueva, sesión única y login con Google | [Autenticación](docs/autenticacion.md) |
| Social | Amigos, presencia en vivo y mensajes directos | [Tiempo real](docs/juego-y-bots.md#tiempo-real) |

## El juego en imágenes

[Ver todos los GIFs](docs/galeria.md), agrupados por flujo.

### Modos de juego

![Selector de modo: contra el bot, sala privada y clasificatoria; se entra al modo contra el bot y se elige la dificultad](docs/media/modos-juego.gif)

### Partida en tiempo real y bots

Cada jugada la valida el servidor y los cambios llegan al tablero por WebSocket, tanto las propias como las del bot.

| Ataque, KO y contraataque | Cambio de turno |
|---|---|
| ![Ataque con el cálculo del daño, KO del rival, carta de premio, nuevo Pokémon Activo del bot y su contraataque](docs/media/ko-respuesta.gif) | ![El jugador asigna una energía y termina el turno; el bot juega y el tablero se actualiza solo](docs/media/partida-turno.gif) |

<!-- GIF: pvp-dos-ventanas.gif — crear una sala privada, el segundo navegador entra con el código; dos ventanas lado a lado: la jugada de uno aparece en la pantalla del otro y se manda un mensaje por el chat -->

### Clasificatoria, ELO y ranking

El jugador entra a la cola, el servidor lo empareja por rating y le avisa por WebSocket. Al cerrar la partida se recalculan ELO, liga y experiencia.

| Emparejamiento | Resultado, ranking y perfil |
|---|---|
| ![Cola clasificatoria: búsqueda de oponente, rival encontrado y cuenta regresiva](docs/media/clasificatoria.gif) | ![Pantalla de victoria con el ELO nuevo, seguida de la tabla de posiciones y el historial del perfil](docs/media/ranking.gif) |

### Colección y mazos

El constructor aplica las reglas mientras se arma el mazo, y la API vuelve a validarlas antes de cada partida.

| Colección | Constructor de mazos |
|---|---|
| ![Colección: inspección de una carta con sus ataques, vista de las cartas que faltan y filtro por tipo de energía](docs/media/coleccion.gif) | ![Constructor de mazos: mazo nuevo, nombre y cartas agregadas mientras se actualiza la lista de requisitos](docs/media/mazos-constructor.gif) |

### Tienda y sobres

La compra de un sobre descuenta el saldo y registra el movimiento en la misma transacción.

| Compra | Revelado |
|---|---|
| ![Compra de un sobre: carrusel de la tienda y confirmación con el saldo antes y después](docs/media/sobres-compra.gif) | ![Apertura del sobre: se desarma, las cinco cartas se revelan una por una y aparece el resumen](docs/media/sobres-revelado.gif) |

### Pagos

Las monedas pagadas se acreditan recién cuando la API verifica el pago contra Mercado Pago (sandbox). Detalle en [Tienda y pagos](docs/pagos.md).

![Paquetes de monedas con precio en pesos y botón de compra](docs/media/monedas.gif)

<!-- GIF: mercadopago-checkout.gif — pago en sandbox, vuelta a la tienda con el saldo actualizado e historial, sin mostrar el mail del comprador ni la tarjeta -->

### Autenticación

Usuario y contraseña o Google; desde una IP nueva se pide además un código por correo. Detalle en [Autenticación](docs/autenticacion.md).

![Ingreso con usuario y contraseña: acceso concedido y entrada al inicio del juego](docs/media/login.gif)

<img src="docs/media/2fa-codigo.png" alt="Pantalla de autenticación de dos factores con los casilleros del código de 6 dígitos y su tiempo de vencimiento" width="480">

<!-- GIF: login-2fa.gif — usuario y contraseña, pantalla del código, ingreso de los 6 dígitos y entrada al juego, sin mostrar el correo -->
<!-- GIF: login-google.gif — botón de Google y vuelta al juego ya ingresado, cortando la selección de cuentas -->

## Arquitectura

![Diagrama de arquitectura: los jugadores entran por Nginx, que sirve la SPA de Angular y reenvía a la API Spring Boot; la API usa PostgreSQL, Redis y MinIO, se integra con Mercado Pago, Google, SMTP y pokemontcg.io, y es observada por Prometheus, Grafana y Tempo](docs/media/arquitectura.svg)

| Pieza | Decisión | Dónde se ve |
|---|---|---|
| Entrada única | Nginx sirve la SPA y hace de proxy; la API no publica puerto | [`FE/nginx.conf`](FE/nginx.conf), [`docker-compose.yml`](docker-compose.yml) |
| Juego | Las acciones entran por REST; los cambios salen por STOMP | [`GameController`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/controller/GameController.java), [`GameEventPublisher`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/adapter/observer/GameEventPublisher.java) |
| Persistencia | PostgreSQL con 60 migraciones Flyway y un snapshot JSON por acción | [`db/migration`](BE/src/main/resources/db/migration), [`JpaSnapshotRepository`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/persistence/JpaSnapshotRepository.java) |
| Estado efímero | Redis: cola de matchmaking, lista negra de JWT, locks, presencia y límites | [`RedisConfig`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/config/RedisConfig.java) |
| Imágenes | MinIO, cargado desde pokemontcg.io en el primer arranque | [`CardSeedRunner`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/seed/CardSeedRunner.java) |
| Operación | Prometheus, Grafana y Tempo en el mismo Compose, con tableros versionados | [`infra/monitoring`](infra/monitoring) |

Componentes, Redis clave por clave y archivos de Compose: [docs/arquitectura.md](docs/arquitectura.md). Diagrama en [PNG](docs/media/arquitectura.png).

## Ingeniería

| Tema | Cómo está resuelto | Código principal |
|---|---|---|
| Tiempo real | El JWT se valida en el `CONNECT` y cada suscripción a una partida o sala se autoriza | [`WebSocketConfig`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/config/WebSocketConfig.java) |
| Motor de juego | Máquina de estados y cadena de handlers para el ataque | [`GameEngine`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/GameEngine.java), [`AttackPipeline`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/pipeline/AttackPipeline.java) |
| Bots | Estrategia por dificultad; la difícil puntúa cada jugada legal | [`BotStrategyRouter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/BotStrategyRouter.java), [`HardTacticalPlanner`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/HardTacticalPlanner.java) |
| Matchmaking | Sorted set en Redis; ventana de ±100 que crece hasta ±300 | [`MatchmakingService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/lobby/service/MatchmakingService.java) |
| Progresión | ELO con K = 32, seis ligas y tope diario de experiencia | [`ProgressionCalculator`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/progression/ProgressionCalculator.java) |
| Sesiones | Access de 15 min, refresh guardado como hash y una sola sesión por usuario con contraseña | [`AuthService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/AuthService.java), [`JwtAuthenticationFilter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/security/JwtAuthenticationFilter.java) |
| Segundo factor | Código hasheado con BCrypt, 5 minutos, bloqueo tras 5 intentos; IP confiable por 7 días | [`TwoFactorService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/TwoFactorService.java) |
| Pagos | Preferencia, sondeo y webhook; el estado se consulta siempre a Mercado Pago | [`MpPaymentServiceImpl`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shop/service/MpPaymentServiceImpl.java) |

## Decisiones técnicas

| Problema | Decisión |
|---|---|
| Dos acciones simultáneas sobre la misma partida, incluido el job de timeouts | [`GameEngine.processAction`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/GameEngine.java) toma un lock distribuido por partida antes de cargar el estado y lo libera después de guardarlo |
| La tabla de posiciones quedaba con el ELO anterior | [`MatchClosureAdapter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/persistence/MatchClosureAdapter.java) refresca la vista materializada después del commit; si falla, la partida queda cerrada igual |
| Cualquier usuario autenticado podía suscribirse al canal de una partida ajena | [`WebSocketConfig`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/config/WebSocketConfig.java) autoriza cada `SUBSCRIBE` y responde igual a una partida ajena que a una inexistente |
| Un bot difícil no debe poder hacer jugadas ilegales | [`HardTacticalPlanner`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/HardTacticalPlanner.java) solo ordena las acciones ya generadas; no crea ninguna |

## Observabilidad

![Recorrido del tablero Sistema de Grafana: CPU, memoria de la JVM, requests por segundo, pool de conexiones y latencia](docs/media/grafana.gif)

| Negocio | Contenedores |
|---|---|
| ![Tablero de negocio: usuarios online, partidas en curso, cola de matchmaking y partidas por hora](docs/media/grafana-negocio.png) | ![Tablero de contenedores: uso de memoria y CPU del servidor y de cada contenedor](docs/media/grafana-contenedores.png) |

| Señal | Implementación |
|---|---|
| Métricas | Prometheus consulta cada 15 s la API, los exporters de PostgreSQL y Redis y cAdvisor ([`prometheus.yml`](infra/monitoring/prometheus.yml)) |
| Métricas del juego | Usuarios, sesiones WebSocket, partidas, cola, sobres, monedas e ingresos ([`CodemonMetrics`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/metrics/CodemonMetrics.java)) |
| Tableros | Sistema, Contenedores, Negocio, PostgreSQL y Redis ([`dashboards`](infra/monitoring/grafana/provisioning/dashboards)) |
| Trazas | OTLP hacia Tempo, muestreo del 100 % configurable ([guía con consultas TraceQL](infra/monitoring/TRACING.md)) |

<!-- GIF: tempo-traza.gif — Grafana Explore con Tempo: abrir la traza de un request y ver la cascada de spans -->

<details>
<summary>Targets de Prometheus</summary>

![Página de targets de Prometheus con la API, PostgreSQL, Redis, cAdvisor y Prometheus en estado UP](docs/media/prometheus-targets.png)

</details>

## API

Contrato OpenAPI generado con springdoc en `/v3/api-docs`. Hoy escanea los paquetes `controllers`, `cards`, `auth` y `friends` ([`application.yml`](BE/src/main/resources/application.yml)).

![Swagger UI de la API: recorrido por los controladores y detalle del endpoint que lista las cartas](docs/media/swagger.gif)

La interfaz de Swagger hoy no carga a través de Nginx (ver [Limitaciones conocidas](#limitaciones-conocidas)); para la grabación, sus archivos se tomaron directamente de la API.

## Calidad

Suite completa del backend, ejecutada el **5 de diciembre de 2026**: **2581 tests, 0 fallos**.

| Cobertura del backend (JaCoCo) | |
|---|---|
| Líneas | 96,3 % |
| Instrucciones | 96,0 % |
| Ramas | 86,6 % |

La medición excluye DTO, entidades, configuración, seeds, métricas, jobs, excepciones y el handler de OAuth2 ([`pom.xml`](BE/pom.xml)).

| Nivel | Herramientas | Dónde |
|---|---|---|
| Unitarios del backend | JUnit 5, Mockito | [`BE/src/test`](BE/src/test) |
| Integración del motor | Mulligan, evolución, knockout y condiciones de victoria | [`GameEngineIntegrationTest`](BE/src/test/java/ar/edu/utn/frc/tup/piii/game/service/GameEngineIntegrationTest.java) |
| Unitarios del front | Karma, Jasmine (no incluidos en la corrida de arriba) | [`FE/src`](FE/src) |
| De punta a punta | Playwright: login hasta el lobby; crear un mazo, abrir una partida PvE y jugar un turno | [`FE/e2e`](FE/e2e) |

## Cómo levantarlo

**Requisitos:** Docker con Compose v2, Bash y conexión a internet en el primer arranque.

```bash
cp .env.example .env     # opcional: el script lo copia si no existe
./start-demo.sh
```

La primera vez la API descarga las imágenes de las cartas y tarda unos minutos más.

| Servicio | URL |
|---|---|
| Juego | <http://localhost:8088> |
| Grafana | <http://localhost:3000> |
| Prometheus | <http://localhost:9090> |

| Para usar | Completar en [`.env`](.env.example) |
|---|---|
| Registro, verificación de cuenta y 2FA | `EMAIL_SMTP_HOST`, `EMAIL_USERNAME`, `EMAIL_PASSWORD` |
| Login con Google | `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_SECRET` |
| Compra de monedas | `MP_ACCESS_TOKEN` (sandbox) |

<details>
<summary><b>Las imágenes de MinIO ya no se pueden descargar de Docker Hub: cómo reemplazarlas</b></summary>

`minio/minio` y `minio/mc` dejaron de estar disponibles, así que `start-demo.sh` falla en una máquina que no las tenga en caché. Crear `docker-compose.minio-fix.yml`:

```yaml
services:
  minio:
    image: bitnamilegacy/minio:2024.9.22
    user: root
    entrypoint: ["minio"]
    command: ["server", "/data", "--console-address", ":9001"]

  minio_setup:
    image: bitnamilegacy/minio-client:2024.9.16
    user: root
    entrypoint: >
      /bin/sh -c "
      mc alias set local http://minio:9000 ${MINIO_USER:-codemon} ${MINIO_PASSWORD:-codemon123};
      mc mb --ignore-existing local/codemon-cards;
      mc anonymous set download local/codemon-cards;
      exit 0;
      "
```

Y levantar con los tres archivos:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml -f docker-compose.minio-fix.yml --env-file .env up -d --build
```

</details>

![Salida de docker ps con los once contenedores del stack, su estado y sus puertos](docs/media/docker-compose-ps.png)

## Limitaciones conocidas

- Swagger UI queda en blanco a través de Nginx: la regla de caché para `.js` y `.css` le gana a `location /swagger-ui` ([`FE/nginx.server.conf`](FE/nginx.server.conf)). El contrato en `/v3/api-docs` sí responde.
- No hay integración continua que compile o ejecute tests; el único [workflow](.github/workflows/project-automation.yml) automatiza issues y pull requests.
- El despliegue del equipo usó HTTP ([`docker-compose.server.yml`](docker-compose.server.yml)); HTTPS quedó pendiente.
- La API admite login con GitHub ([`application.yml`](BE/src/main/resources/application.yml)), pero la [pantalla de ingreso](FE/src/app/features/auth/login/login.component.ts) solo ofrece Google.

## Mi rol

<!-- TODO Facundo: una o dos frases sobre tu rol dentro del equipo (cómo se repartieron los tres equipos, de qué te encargabas). -->

**228 commits** en el repositorio del equipo al cierre de la entrega (**27 de junio de 2026**), **190** sin contar merges, medidos con `git shortlog -sne` sobre dos identidades de Git. Sin merges es la cifra más alta del equipo (la siguiente es 184). Cerca de la mitad de esos 190 pertenecen a un mundo 3D experimental que se retiró antes de entregar.

<!-- TODO Facundo: hay además 145 commits sin merges (146 en total) firmados con tu correo pero con el nombre de usuario de otra persona del equipo. No están contados. Confirmá de quién son. -->

| Área (según los commits a mi nombre) | Ejemplo en el código |
|---|---|
| Trazas distribuidas | [`tempo.yaml`](infra/monitoring/tempo.yaml) y la configuración OTLP de [`application.yml`](BE/src/main/resources/application.yml) |
| Métricas y presencia (activo, ausente, en partida) | [`CodemonMetrics`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/metrics/CodemonMetrics.java), [`PresenceWsController`](BE/src/main/java/ar/edu/utn/frc/tup/piii/friends/controller/PresenceWsController.java) |
| Sesiones e IP de confianza | [`auth.service.ts`](FE/src/app/features/auth/shared/auth.service.ts), [`TrustedIpRepository`](BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/repository/TrustedIpRepository.java) |
| Modo de partida visible para los amigos | [`FriendsServiceImpl`](BE/src/main/java/ar/edu/utn/frc/tup/piii/friends/service/FriendsServiceImpl.java) |
| Chat de los bots en español e inglés | [`BotChatService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/service/BotChatService.java) |
| Tienda, rendimiento del front y sonido | [`shop.component.ts`](FE/src/app/features/shop/shop/shop.component.ts), [`audio.service.ts`](FE/src/app/shared/services/audio.service.ts) |
| Tests y entregables | [`full-flow.spec.ts`](FE/e2e/full-flow.spec.ts), [`GameEngineIntegrationTest`](BE/src/test/java/ar/edu/utn/frc/tup/piii/game/service/GameEngineIntegrationTest.java), documentación |

<!-- TODO Facundo: revisar la lista y agregar lo que hiciste sin commit propio (liderazgo, deploy en el servidor, revisiones). -->

**Correcciones posteriores a la entrega** (diciembre de 2026):

| Problema | Arreglo |
|---|---|
| El ranking no se actualizaba al terminar una clasificatoria | Refresco después del commit en [`MatchClosureAdapter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/persistence/MatchClosureAdapter.java) |
| El porcentaje de victorias se mostraba como fracción | [`leaderboard.component.ts`](FE/src/app/features/leaderboard/pages/leaderboard/leaderboard.component.ts) |
| Las rutas inexistentes respondían 500 | 404 en [`GlobalExceptionHandler`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/exception/GlobalExceptionHandler.java) |
| El login con Google perdía el puerto detrás del proxy | Encabezados reenviados en [`FE/nginx.conf`](FE/nginx.conf) y [`nginx.server.conf`](FE/nginx.server.conf) |
| Faltaba un texto traducido en el tablero | [`es.json`](FE/public/i18n/es.json) y [`en.json`](FE/public/i18n/en.json) |
| Dos paneles de Grafana se leían mal | [`codemon-sistema.json`](infra/monitoring/grafana/provisioning/dashboards/codemon-sistema.json) |

## Documentación

| Documento | Contenido |
|---|---|
| [Galería](docs/galeria.md) | Todos los GIFs, agrupados por flujo |
| [Arquitectura](docs/arquitectura.md) | Componentes, Nginx, PostgreSQL, Redis, MinIO y Docker Compose |
| [Autenticación](docs/autenticacion.md) | Tokens, sesión única, IP de confianza, 2FA y OAuth2 |
| [Juego y bots](docs/juego-y-bots.md) | Motor, dificultades, matchmaking, ELO y WebSocket |
| [Tienda y pagos](docs/pagos.md) | Mercado Pago, sobres, colección y mazos |
| [Entrega original](docs/README-equipo.md) | El README del equipo y el [índice de su documentación](docs/INDICE.md) |

## Equipo y créditos

Trabajo práctico integrador desarrollado en equipo.

<!-- TODO Facundo: nombres con su permiso -->

Datos e imágenes de las cartas: [pokemontcg.io](https://pokemontcg.io), set XY1.

<!-- TODO Facundo: créditos de música y efectos de sonido (hay commits que mencionan Epidemic Sound; revisar la licencia antes de hacer público el repo) y de los modelos 3D que quedan en el historial. -->
