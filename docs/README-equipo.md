> README original del equipo (versión entregada). Se conserva sin cambios de contenido; solo se ajustaron las rutas relativas. El README actual está en [la raíz](../README.md).

<p align="center">
  <img src="assets/banner.jpg" alt="Codemon TCG" width="100%" />
</p>

<h1 align="center">CODEMON TCG</h1>

Codemon TCG es un juego de cartas coleccionables online inspirado en Pokemon TCG, construido como Trabajo Practico Integrador de Programacion III - UTN-FRC.

El proyecto permite jugar partidas en tiempo real con mazos de 60 cartas del set **XY1** (146 cartas), coleccionar cartas, abrir sobres, armar mazos, competir por ranking y enfrentarse a un bot con personalidad argentina.

> 📋 **¿Evaluando el proyecto?** Mapa de cada entregable obligatorio → ubicación exacta en **[docs/ENTREGABLES.md](ENTREGABLES.md)**.

---

## Que es

Codemon TCG es una aplicacion fullstack que integra frontend, backend, base de datos, tiempo real e infraestructura Docker para ofrecer una experiencia jugable de cartas coleccionables.

Incluye:

- Autenticacion con JWT, refresh tokens y 2FA por email.
- Catalogo de cartas XY1 con imagenes almacenadas en MinIO.
- Coleccion personal, apertura de sobres y tienda con Mercado Pago sandbox.
- Constructor y validador de mazos.
- Partidas PvE contra bot, salas privadas y matchmaking ranked por ELO.
- Comunicacion en tiempo real por WebSocket STOMP.
- Ranking, estadisticas, perfil de usuario y monitoreo con Prometheus/Grafana.

---

## Stack tecnologico

| Capa | Tecnologia |
|---|---|
| Backend | Java 21 · Spring Boot 3.x · Spring Security · WebSocket STOMP |
| Frontend | Angular 21+ · TypeScript strict · Tailwind CSS 3 · SockJS/StompJS |
| Base de datos | PostgreSQL 16 · Flyway (60 migraciones) · Redis 7 |
| Almacenamiento | MinIO · imagenes de cartas (small + large) |
| Gateway | Nginx · local `http://localhost:8088` · produccion `http://capa8.servidin.net.ar` (HTTP:80; HTTPS pendiente) |
| Monitoreo | Prometheus · Grafana |
| Pagos | Mercado Pago API (sandbox) |
| Testing | JUnit 5 · Mockito · Testcontainers · Playwright E2E |

Mas detalle: [docs/01-producto/TECNOLOGIAS.md](01-producto/TECNOLOGIAS.md).

---

## Arquitectura

```mermaid
flowchart LR
    Browser["Browser<br/>localhost:8088 (local)<br/>capa8.servidin.net.ar:80 (prod)"]

    subgraph Docker["Docker Compose"]
        Nginx["Nginx<br/>gateway"]
        Angular["Angular 21+"]
        API["Spring Boot<br/>Java 21"]
        PG[("PostgreSQL 16")]
        Redis[("Redis 7")]
        MinIO[("MinIO<br/>imagenes")]
        Prom["Prometheus"]
        Graf["Grafana"]
    end

    MP["Mercado Pago<br/>externo"]

    Browser -->|"HTTP / WS"| Nginx
    Nginx -->|"/"| Angular
    Nginx -->|"/api /ws"| API
    Nginx -->|"/minio"| MinIO
    API --> PG
    API --> Redis
    API --> MinIO
    API <-->|"pagos / webhooks"| MP
    Prom -->|"scraping"| API
    Graf -->|"query"| Prom
```

El entorno local usa Nginx como gateway unico en `http://localhost:8088`. El despliegue productivo actual sirve por **HTTP en el puerto 80** (`http://capa8.servidin.net.ar`) usando el overlay `docker-compose.server.yml`. La migracion a HTTPS (dominio + TLS) esta documentada como mejora futura.

- Gateway local: [docs/07-infraestructura/GATEWAY_LOCAL.md](07-infraestructura/GATEWAY_LOCAL.md)
- Manual de despliegue (produccion real, HTTP:80): [docs/07-infraestructura/MANUAL_DESPLIEGUE.md](07-infraestructura/MANUAL_DESPLIEGUE.md)
- Produccion HTTPS (futuro): [docs/07-infraestructura/GATEWAY_PRODUCCION_HTTPS.md](07-infraestructura/GATEWAY_PRODUCCION_HTTPS.md)

---

## Quick Start — Evaluacion / Demo

Forma recomendada para **levantar el proyecto completo en una sola maquina** (todo
local: API, frontend, PostgreSQL, Redis, MinIO y monitoreo), sin tunnel ni servidor
remoto. Pensada para evaluadores.

**Requisitos:** Docker Desktop instalado y corriendo.

```bash
# 1. (Recomendado) Colocar el .env que entregamos aparte en la raiz del repo.
#    Viene con las credenciales reales de email y Mercado Pago sandbox.
#    Si no tenes el .env, el script lo genera automaticamente con valores por
#    defecto — la app arranca igual, pero el email de verificacion no funciona.

# 2. Un solo comando: construye y levanta TODO el stack
./start-demo.sh
```

El script valida que Docker este corriendo, genera el `.env` si falta, y levanta:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml --env-file .env up -d --build
```

**Primera corrida:** la API descarga ~292 imagenes de cartas desde `images.pokemontcg.io`
en paralelo y las sube al MinIO local. Esto puede tardar **5-10 minutos** segun la
conexion. El script te indica como seguir el progreso.

**Corridas siguientes:** las imagenes ya estan en MinIO — la API arranca en ~1-2 minutos.

```bash
# Ver el progreso del seed inicial (esperar "146 cards loaded successfully")
docker compose -f docker-compose.yml -f docker-compose.demo.yml logs -f api

# Una vez lista: abrir la app
open http://localhost:8088
```

El overlay `docker-compose.demo.yml` agrega los contenedores locales de **PostgreSQL,
Redis y MinIO** (en el `docker-compose.yml` base estan desactivados porque el equipo de
desarrollo los consume desde un servidor remoto via tunnel) y reconfigura la API para
conectarse a ellos dentro de la red Docker. **Nada sensible vive en el repositorio** — las
credenciales de email, OAuth y Mercado Pago salen del `.env` local.

Flujo de registro para probar la app (requiere `.env` con credenciales de email reales):

1. Ir a http://localhost:8088 → **Registrarse**.
2. Revisar el email → llega un codigo de verificacion de 6 digitos.
3. Ingresar el codigo en la app → login habilitado → acceso a juego, mazos y tienda.

Comandos utiles del stack de demo:

```bash
# Estado de los contenedores
docker compose -f docker-compose.yml -f docker-compose.demo.yml ps

# Logs de la API en vivo
docker compose -f docker-compose.yml -f docker-compose.demo.yml logs -f api

# Detener (preserva datos en volumes)
docker compose -f docker-compose.yml -f docker-compose.demo.yml down

# Detener y borrar todo (reset completo)
docker compose -f docker-compose.yml -f docker-compose.demo.yml down -v
```

Verificacion rapida:

```bash
curl http://localhost:8088/actuator/health
curl http://localhost:8088/api/cards?size=3
```

> **Desarrollo:** el equipo usa `docker compose up -d --build` (sin overlay) apuntando a
> la infraestructura compartida via `tunnel.sh`. Si vas a desarrollar o necesitas mas
> comandos, lee [CONTRIBUTING.md](../CONTRIBUTING.md).

---

## Servicios principales

| Servicio | URL |
|---|---|
| Aplicacion (gateway) | http://localhost:8088 |
| Swagger UI | http://localhost:8088/swagger-ui.html |
| Grafana | http://localhost:3000 |
| Prometheus | http://localhost:9090 |
| MinIO Console | http://localhost:9001 |
| PostgreSQL | localhost:5433 |

Credenciales locales y detalles de verificacion: [CONTRIBUTING.md](../CONTRIBUTING.md#servicios-y-verificacion).

---

## Testing y cobertura

```bash
# Backend: tests (unitarios + integración) y reporte de cobertura JaCoCo
cd BE && ./mvnw test
open BE/target/site/jacoco/index.html      # reporte de cobertura

# Frontend: unitarios y E2E (stack levantado en localhost:8088)
cd FE && npm test                          # unitarios (Karma)
cd FE && npm run e2e                        # E2E (Playwright)
```

Guía completa (niveles, casos de integración, E2E del flujo): [docs/05-referencia-tecnica/TESTING_Y_COBERTURA.md](05-referencia-tecnica/TESTING_Y_COBERTURA.md).

---

## Estructura del repositorio

```text
codemon/
├── BE/                         Backend Spring Boot (Java 21)
├── FE/                       Frontend Angular 21+
├── infra/monitoring/            Prometheus + Grafana
├── scripts/                     Tooling de verificacion, trazabilidad y sync
├── docs/                        Documentacion completa del proyecto
├── docker-compose.yml           Stack base (DB/Redis/MinIO via tunnel remoto)
├── docker-compose.demo.yml      Overlay de demo/evaluacion (infra 100% local)
├── docker-compose.server.yml    Overlay de produccion (HTTP:80, infra propia)
├── start-demo.sh                Levanta la demo completa con un comando
├── .env.example                 Plantilla de variables de entorno
└── CONTRIBUTING.md              Guia para desarrolladores
```

Mapa completo de documentacion: [docs/INDICE.md](INDICE.md).

---

## Documentacion

| Quiero... | Leer |
|---|---|
| Ver el mapa de entregables (rúbrica) | [docs/ENTREGABLES.md](ENTREGABLES.md) |
| Correr tests y ver cobertura | [docs/05-referencia-tecnica/TESTING_Y_COBERTURA.md](05-referencia-tecnica/TESTING_Y_COBERTURA.md) |
| Entender el proyecto como visitante | [README.md](../README.md) |
| Trabajar en el proyecto | [CONTRIBUTING.md](../CONTRIBUTING.md) |
| Ver el mapa completo de docs | [docs/INDICE.md](INDICE.md) |
| Empezar desde cero como dev | [docs/03-equipos/GUIA_PRIMER_DIA.md](03-equipos/GUIA_PRIMER_DIA.md) |
| Revisar la especificacion funcional del producto | [docs/01-producto/ESPECIFICACION_PRODUCTO.md](01-producto/ESPECIFICACION_PRODUCTO.md) |
| Consultar planificacion Scrum | [docs/02-planificacion/README.md](02-planificacion/README.md) |
| Ver contratos de API | [docs/05-referencia-tecnica/CONTRATOS_API.md](05-referencia-tecnica/CONTRATOS_API.md) |
| Desplegar en produccion | [docs/07-infraestructura/MANUAL_DESPLIEGUE.md](07-infraestructura/MANUAL_DESPLIEGUE.md) |
| Decisiones de diseño y patrones | [docs/05-referencia-tecnica/PATRONES_DISENO.md](05-referencia-tecnica/PATRONES_DISENO.md) |
| Consultar reglas del juego | [docs/06-reglas-juego/REGLAS_INDEX.md](06-reglas-juego/REGLAS_INDEX.md) |

---

## Organizacion del trabajo

El proyecto se organiza con Scrum, sprints semanales, tres equipos de trabajo y gates de sincronizacion entre frontend, backend e infraestructura.

- Planificacion, backlog, sprints y gates: [docs/02-planificacion/README.md](02-planificacion/README.md)
- Equipos y responsabilidades: [docs/02-planificacion/04_proceso/EQUIPOS.md](02-planificacion/04_proceso/EQUIPOS.md)
- Guias por equipo: [docs/03-equipos/](03-equipos/)

---

## Integrantes

<table>
  <tr>
    <td align="center">
      <a href="https://github.com/facundosoria">
        <img src="https://github.com/facundosoria.png" width="88" alt="Facu"/><br/>
        <sub><b>Facu</b></sub>
      </a>
    </td>
    <td align="center">
      <a href="https://github.com/Brf93">
        <img src="https://github.com/Brf93.png" width="88" alt="Franco"/><br/>
        <sub><b>Franco</b></sub>
      </a>
    </td>
    <td align="center">
      <a href="https://github.com/421498-1w1-Fernandez-Gonzalo">
        <img src="https://github.com/421498-1w1-Fernandez-Gonzalo.png" width="88" alt="Gonza"/><br/>
        <sub><b>Gonza</b></sub>
      </a>
    </td>
    <td align="center">
      <a href="https://github.com/zamjoaco">
        <img src="https://github.com/zamjoaco.png" width="88" alt="Joaco"/><br/>
        <sub><b>Joaco</b></sub>
      </a>
    </td>
    <td align="center">
      <a href="https://github.com/412432-Castelli-Nicolas-Francisco">
        <img src="https://github.com/412432-Castelli-Nicolas-Francisco.png" width="88" alt="Nico"/><br/>
        <sub><b>Nico</b></sub>
      </a>
    </td>
    <td align="center">
      <a href="https://github.com/Rafacastro421272">
        <img src="https://github.com/Rafacastro421272.png" width="88" alt="Rafa"/><br/>
        <sub><b>Rafa</b></sub>
      </a>
    </td>
  </tr>
</table>
