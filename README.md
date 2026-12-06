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

### Autenticación

Usuario y contraseña o Google; desde una IP nueva se pide además un código por correo. Detalle en [Autenticación](docs/autenticacion.md).

![Ingreso con usuario y contraseña: acceso concedido y entrada al inicio del juego](docs/media/login.gif)

Desde una IP nueva el login pide un código de 6 dígitos que llega por correo: recorrido completo, con el mail abierto en un buzón de prueba (Mailpit).

![Login con 2FA: usuario y contraseña, pantalla del código, el mail en Mailpit y entrada al juego](docs/media/login-2fa.gif)

<img src="docs/media/mail-2fa.png" alt="Mail del código de acceso: diseño oscuro con dorado, el código de 6 dígitos en grande y su vencimiento de 5 minutos" width="480">
<img src="docs/media/2fa-codigo.png" alt="Pantalla de autenticación de dos factores con los casilleros del código de 6 dígitos y su tiempo de vencimiento" width="480">

## Arquitectura

![Diagrama de arquitectura: los jugadores entran por Nginx, que sirve la SPA de Angular y reenvía a la API Spring Boot; la API usa PostgreSQL, Redis y MinIO, se integra con Mercado Pago, Google, SMTP y pokemontcg.io, y es observada por Prometheus, Grafana y Tempo](docs/media/arquitectura.svg)

| Pieza | Decisión | Dónde se ve |
|---|---|---|
| Entrada única | Nginx sirve la SPA y hace de proxy; la API no publica puerto | [`FE/nginx.conf`](FE/nginx.conf), [`docker-compose.yml`](docker-compose.yml) |
| Juego | Las acciones entran por REST; los cambios salen por STOMP | [`GameController`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/controller/GameController.java), [`GameEventPublisher`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/adapter/observer/GameEventPublisher.java) |
| Persistencia | PostgreSQL con 61 migraciones Flyway y un snapshot JSON por acción | [`db/migration`](BE/src/main/resources/db/migration), [`JpaSnapshotRepository`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/persistence/JpaSnapshotRepository.java) |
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

<details>
<summary>Targets de Prometheus</summary>

![Página de targets de Prometheus con la API, PostgreSQL, Redis, cAdvisor y Prometheus en estado UP](docs/media/prometheus-targets.png)

</details>

## API

Contrato OpenAPI generado con springdoc en `/v3/api-docs`. Hoy escanea los paquetes `controllers`, `cards`, `auth` y `friends` ([`application.yml`](BE/src/main/resources/application.yml)).

![Swagger UI de la API: recorrido por los controladores y detalle del endpoint que lista las cartas](docs/media/swagger.gif)

Con el stack levantado, Swagger UI se abre en <http://localhost:8088/swagger-ui/index.html>.

## Calidad

Suite completa del backend, ejecutada el **6 de diciembre de 2026**: **2603 tests, 0 fallos**.

| Cobertura del backend (JaCoCo) | |
|---|---|
| Líneas | 96,5 % |
| Instrucciones | 96,2 % |
| Ramas | 86,8 % |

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
| Grafana (`GRAFANA_USER` / `GRAFANA_PASSWORD` del `.env`; en el de ejemplo, `admin` / `admin`) | <http://localhost:3000> |
| Prometheus | <http://localhost:9090> |

### Modo demo sin configuración

No hace falta completar nada: [`start-demo.sh`](start-demo.sh) copia [`.env.example`](.env.example) y con esos valores levanta el stack.

#### Cómo entrar sin correo

Sin servidor de correo, la API escribe en su log los códigos de verificación y de 2FA. Para verlos:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml --env-file .env logs api | grep "DEMO sin SMTP"
```

| Cuenta | Cómo entrar | Con qué arranca |
|---|---|---|
| Nueva | Registrarse en <http://localhost:8088> con cualquier correo (puede ser inventado) y cargar el código del log en la pantalla de verificación | 3 mazos iniciales para jugar; colección vacía y 0 monedas |
| De prueba: `master` / `master1234` | Al entrar desde una IP nueva pide el 2FA: el código está en el log | Las 146 cartas y 9.999.999 monedas; sin mazos |

El código solo se escribe en el log si lo habilita [`docker-compose.demo.yml`](docker-compose.demo.yml) **y** `EMAIL_USERNAME` está vacío ([`EmailService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/EmailService.java)). La demo es para uso local: `master` tiene una contraseña pública.

#### Ver los mails sin una cuenta de correo

Para ver cómo quedan los mails (código de 2FA, verificación de cuenta, recuperar contraseña) sin configurar SMTP, el overlay opcional [`docker-compose.mail.yml`](docker-compose.mail.yml) suma [Mailpit](https://mailpit.axllent.org/) (`axllent/mailpit:v1.34.0`) y apunta la API a él (`mailpit:1025`, sin TLS ni usuario):

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml -f docker-compose.mail.yml --env-file .env up -d --build
```

Los mails se leen en <http://127.0.0.1:8025> (solo en loopback). Con este overlay los códigos **ya no** van al log: llegan al buzón. Es solo para desarrollo; sin `-f docker-compose.mail.yml` todo queda como antes.

#### Qué funciona sin tocar nada

| Función | Cómo probarla |
|---|---|
| Juego contra bots (fácil, medio y difícil) | Con una cuenta nueva se juega directamente; con `master`, primero hay que armar un mazo |
| Colección | `master` ve las 146 cartas; una cuenta nueva la tiene vacía |
| Mazos | Una cuenta nueva ya trae 3; con `master` se arma uno en el constructor, que tiene autocompletado |
| Tienda: comprar y abrir sobres | **Con `master`.** Una cuenta nueva arranca con 0 monedas y las partidas no las otorgan |
| Clasificatoria y ranking | Dos cuentas distintas en dos navegadores (o una ventana privada), ambas en la cola |
| Grafana y Prometheus | <http://localhost:3000> (`admin` / `admin`) y <http://localhost:9090> |

#### Qué no funciona sin configurar

| Qué | Sin configurar | Variables de `.env` | Dónde conseguirlas |
|---|---|---|---|
| Correo: verificación de cuenta, 2FA y recuperar contraseña | No se envía nada. Los códigos de verificación y 2FA salen en el log; **recuperar contraseña no funciona** | `EMAIL_USERNAME`, `EMAIL_PASSWORD` (servidor por defecto `smtp.gmail.com:587`, en `EMAIL_SMTP_HOST` y `EMAIL_SMTP_PORT`) | Con Gmail: la dirección y una [contraseña de aplicación](https://myaccount.google.com/apppasswords), que requiere verificación en dos pasos ([ayuda de Google](https://support.google.com/accounts/answer/185833)) |
| Login con Google | El botón lleva a un error de Google (`The OAuth client was not found`) | `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_SECRET` | [Google Cloud → Credenciales](https://console.cloud.google.com/apis/credentials): ID de cliente OAuth de tipo aplicación web, con el URI de redireccionamiento `http://localhost:8088/login/oauth2/code/google` |
| Compra de monedas con Mercado Pago | Los paquetes se listan, pero la API responde con error al intentar comprar | `MP_ACCESS_TOKEN` (dejar `MP_SANDBOX=true`) | El Access Token **de prueba** de una aplicación de Mercado Pago Developers ([cómo obtener las credenciales](https://www.mercadopago.com.ar/developers/es/docs/checkout-pro/additional-content/credentials)) |

Después de editar `.env`, volver a ejecutar `./start-demo.sh`.

Lo que funciona y lo que no sin configurar se probó el 5 de diciembre de 2026 en un clon nuevo del repositorio. El envío de correo, el ingreso con Google y el pago **no** se probaron ahí con credenciales; de Google se comprobó que la API pide ese URI de redireccionamiento.

#### Sobre las imágenes de MinIO

La demo usa `bitnamilegacy/minio` y `bitnamilegacy/minio-client` porque las oficiales (`minio/minio` y `minio/mc`) ya no se descargan de Docker Hub. Son imágenes archivadas, sin actualizaciones: sirven para la demo local, **no para producción**. [`docker-compose.server.yml`](docker-compose.server.yml) apunta a las mismas para no quedar con una referencia rota, pero ese despliegue no se probó con ellas.

![Salida de docker ps con los once contenedores del stack, su estado y sus puertos](docs/media/docker-compose-ps.png)

## Limitaciones conocidas

- No hay integración continua que compile o ejecute tests; el único [workflow](.github/workflows/project-automation.yml) automatiza issues y pull requests.
- El despliegue del equipo usó HTTP ([`docker-compose.server.yml`](docker-compose.server.yml)); HTTPS quedó pendiente.
- La API admite login con GitHub ([`application.yml`](BE/src/main/resources/application.yml)), pero la [pantalla de ingreso](FE/src/app/features/auth/login/login.component.ts) solo ofrece Google.

## Mi rol

Trabajé sobre todo en backend e infraestructura: la observabilidad completa (Prometheus, Grafana, Tempo y cAdvisor), las sesiones y la autenticación (IP de confianza, verificación por correo), los pagos con Mercado Pago y el despliegue en el servidor del equipo.

| Área (según los commits a mi nombre) | Ejemplo en el código |
|---|---|
| Trazas distribuidas | [`tempo.yaml`](infra/monitoring/tempo.yaml) y la configuración OTLP de [`application.yml`](BE/src/main/resources/application.yml) |
| Métricas y presencia (activo, ausente, en partida) | [`CodemonMetrics`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/metrics/CodemonMetrics.java), [`PresenceWsController`](BE/src/main/java/ar/edu/utn/frc/tup/piii/friends/controller/PresenceWsController.java) |
| Sesiones e IP de confianza | [`auth.service.ts`](FE/src/app/features/auth/shared/auth.service.ts), [`TrustedIpRepository`](BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/repository/TrustedIpRepository.java) |
| Modo de partida visible para los amigos | [`FriendsServiceImpl`](BE/src/main/java/ar/edu/utn/frc/tup/piii/friends/service/FriendsServiceImpl.java) |
| Chat de los bots en español e inglés | [`BotChatService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/service/BotChatService.java) |
| Tienda, rendimiento del front y sonido | [`shop.component.ts`](FE/src/app/features/shop/shop/shop.component.ts), [`audio.service.ts`](FE/src/app/shared/services/audio.service.ts) |
| Tests y entregables | [`full-flow.spec.ts`](FE/e2e/full-flow.spec.ts), [`GameEngineIntegrationTest`](BE/src/test/java/ar/edu/utn/frc/tup/piii/game/service/GameEngineIntegrationTest.java), documentación |

**Correcciones posteriores a la entrega** (diciembre de 2026):

| Problema | Arreglo |
|---|---|
| El ranking no se actualizaba al terminar una clasificatoria | Refresco después del commit en [`MatchClosureAdapter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/persistence/MatchClosureAdapter.java) |
| El porcentaje de victorias se mostraba como fracción | [`leaderboard.component.ts`](FE/src/app/features/leaderboard/pages/leaderboard/leaderboard.component.ts) |
| Las rutas inexistentes respondían 500 | 404 en [`GlobalExceptionHandler`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/exception/GlobalExceptionHandler.java) |
| El login con Google perdía el puerto detrás del proxy | Encabezados reenviados en [`FE/nginx.conf`](FE/nginx.conf) y [`nginx.server.conf`](FE/nginx.server.conf) |
| La IP del cliente se podía declarar desde afuera | La fija Nginx y la API no lee encabezados: [`ClientIp`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/net/ClientIp.java) |
| Actuator estaba publicado entero | Solo `/actuator/health` sale por Nginx: [`FE/nginx.conf`](FE/nginx.conf) |
| El login social pasaba los tokens por la URL | Código de un solo uso canjeado por POST: [`OAuthCodeService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/OAuthCodeService.java) |
| Dos confirmaciones de un mismo pago podían pisarse | Cambio de estado condicional e id de pago único: [`MpPaymentServiceImpl`](BE/src/main/java/ar/edu/utn/frc/tup/piii/shop/service/MpPaymentServiceImpl.java) |
| Swagger UI quedaba en blanco a través de Nginx | `location ^~ /swagger-ui`, para que no la capture la regla de caché de `.js` y `.css`: [`FE/nginx.conf`](FE/nginx.conf) |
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

Equipo del trabajo práctico de Programación III, UTN FRC 2026.

| Integrante | GitHub |
|---|---|
| Facundo Soria | [@facundosoria](https://github.com/facundosoria) |
| Rafael Castro | [@Rafacastro421272](https://github.com/Rafacastro421272) |
| Gonzalo Fernández | [@421498-1w1-Fernandez-Gonzalo](https://github.com/421498-1w1-Fernandez-Gonzalo) |
| Joaquin Zambrano | [@zamjoaco](https://github.com/zamjoaco) |
| Franco Brizzio | [@Brf93](https://github.com/Brf93) |
| Nicolás Castelli | [@412432-Castelli-Nicolas-Francisco](https://github.com/412432-Castelli-Nicolas-Francisco) |

Datos e imágenes de las cartas: [pokemontcg.io](https://pokemontcg.io), set XY1.

Música y efectos de sonido: Epidemic Sound.
