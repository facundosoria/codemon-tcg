# Levantar el proyecto en local

[← README](../README.md)

## Arranque

Hace falta Docker con Compose v2 y conexión a internet en el primer arranque.

```bash
./start-demo.sh
```

[`start-demo.sh`](../start-demo.sh) es un script de Bash. En Windows se corre desde Git Bash o WSL. En PowerShell se puede hacer lo mismo a mano:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose -f docker-compose.yml -f docker-compose.demo.yml --env-file .env up -d --build
```

El script hace esto:

1. Si no existe `.env`, lo copia de [`.env.example`](../.env.example). Con esos valores el stack levanta sin configurar nada.
2. Comprueba que Docker esté corriendo.
3. Construye y levanta todo con [`docker-compose.yml`](../docker-compose.yml) más [`docker-compose.demo.yml`](../docker-compose.demo.yml), que agrega PostgreSQL, Redis y MinIO locales.

La primera vez la API descarga las imágenes de las cartas y las sube a MinIO. Puede tardar entre 5 y 10 minutos. Las siguientes arranca en 1 o 2 minutos. El avance se ve en el log, y la API está lista cuando aparece `cards loaded successfully`:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml logs -f api
```

Para ver el estado o bajar el stack:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml ps
docker compose -f docker-compose.yml -f docker-compose.demo.yml down
```

![Salida de docker ps con los once contenedores del stack, su estado y sus puertos](media/docker-compose-ps.png)

## URLs

| Servicio | URL |
|---|---|
| Juego | <http://localhost:8088> |
| Swagger UI | <http://localhost:8088/swagger-ui/index.html> |
| Grafana (`GRAFANA_USER` / `GRAFANA_PASSWORD` del `.env`; en el de ejemplo, `admin` / `admin`) | <http://localhost:3000> |
| Prometheus | <http://localhost:9090> |
| Mailpit, solo con el overlay de correo | <http://127.0.0.1:8025> |

## Cuentas

| Cuenta | Con qué arranca |
|---|---|
| `demo` / `demo1234` | 21.500 monedas, 3 mazos iniciales y 15 cartas en la colección |
| `master` / `master1234` | Las 146 cartas y 9.999.999 monedas; sin mazos |
| Nueva | 3 mazos iniciales; colección vacía y 0 monedas |

Una cuenta nueva se crea registrándose en <http://localhost:8088> con cualquier correo (puede ser inventado) y cargando el código de verificación.

Con `demo` y `master`, el primer ingreso desde una IP nueva pide el código de 2FA. Sale en el log de la API ([Entrar sin correo](#entrar-sin-correo)).

Las contraseñas de `demo` y `master` son públicas. Sirven para probar en local.

### La cuenta `demo`

La crea [`DemoAccountSeedRunner`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/seed/DemoAccountSeedRunner.java) al arrancar la API, solo si `DEMO_SEED_ACCOUNT` es `true`. Esa variable y la contraseña (`DEMO_ACCOUNT_PASSWORD`) las define únicamente [`docker-compose.demo.yml`](../docker-compose.demo.yml). Por defecto está apagada, así que con [`docker-compose.server.yml`](../docker-compose.server.yml) la cuenta no se crea.

- Arranca con 25.000 monedas y abre un sobre XY1 Basic, uno Holo y uno EX (3.500 monedas). Por eso quedan 21.500 y 15 cartas.
- Los mazos son los mismos tres que recibe cualquier cuenta al registrarse.
- Tiene el correo verificado y entra por el login normal, con el 2FA por IP nueva como cualquier otra cuenta.
- Si ya existe un usuario `demo`, no lo toca.

## Entrar sin correo

Sin servidor de correo, la API escribe en su log los códigos de verificación y de 2FA. Para verlos:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml --env-file .env logs api | grep "DEMO sin SMTP"
```

El código solo se escribe en el log si lo habilita [`docker-compose.demo.yml`](../docker-compose.demo.yml) **y** `EMAIL_USERNAME` está vacío ([`EmailService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/EmailService.java)).

## Ver los mails con Mailpit

Para ver cómo quedan los mails (código de 2FA, verificación de cuenta, recuperar contraseña) sin configurar SMTP hay un overlay opcional, [`docker-compose.mail.yml`](../docker-compose.mail.yml). Suma [Mailpit](https://mailpit.axllent.org/) (`axllent/mailpit:v1.34.0`) y apunta la API a él (`mailpit:1025`, sin TLS ni usuario).

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml -f docker-compose.mail.yml --env-file .env up -d --build
```

Los mails se leen en <http://127.0.0.1:8025> (solo en loopback). Con este overlay los códigos **ya no** van al log, llegan al buzón. Es solo para desarrollo. Sin `-f docker-compose.mail.yml` todo queda como antes.

Más detalle en [Autenticación](autenticacion.md#ver-los-mails-en-desarrollo).

## Qué se puede probar sin configurar

| Función | Cómo probarla |
|---|---|
| Juego contra bots (fácil, medio y difícil) | Con `demo` o con una cuenta nueva se juega directamente. Con `master`, primero hay que armar un mazo |
| Colección | `master` ve las 146 cartas, `demo` las de sus tres sobres y una cuenta nueva la tiene vacía |
| Mazos | `demo` y las cuentas nuevas traen 3. Con `master` se arma uno en el constructor, que tiene autocompletado |
| Tienda: comprar y abrir sobres | Con `demo` o con `master`. Una cuenta nueva arranca con 0 monedas y las partidas no las otorgan |
| Clasificatoria y ranking | Dos cuentas distintas en dos navegadores (o una ventana privada), ambas en la cola |
| Grafana y Prometheus | <http://localhost:3000> (`admin` / `admin`) y <http://localhost:9090> |

## Qué necesita configuración

| Qué | Sin configurar | Variables de `.env` | Dónde conseguirlas |
|---|---|---|---|
| Correo: verificación de cuenta, 2FA y recuperar contraseña | No se envía nada. Los códigos de verificación y 2FA salen en el log; **recuperar contraseña no funciona** | `EMAIL_USERNAME`, `EMAIL_PASSWORD` (servidor por defecto `smtp.gmail.com:587`, en `EMAIL_SMTP_HOST` y `EMAIL_SMTP_PORT`) | Con Gmail: la dirección y una [contraseña de aplicación](https://myaccount.google.com/apppasswords), que requiere verificación en dos pasos ([ayuda de Google](https://support.google.com/accounts/answer/185833)) |
| Login con Google | El botón lleva a un error de Google (`The OAuth client was not found`) | `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_SECRET` | [Google Cloud → Credenciales](https://console.cloud.google.com/apis/credentials): ID de cliente OAuth de tipo aplicación web, con el URI de redireccionamiento `http://localhost:8088/login/oauth2/code/google` |
| Compra de monedas con Mercado Pago | Los paquetes se listan, pero la API responde con error al intentar comprar | `MP_ACCESS_TOKEN` (dejar `MP_SANDBOX=true`) | El Access Token **de prueba** de una aplicación de Mercado Pago Developers ([cómo obtener las credenciales](https://www.mercadopago.com.ar/developers/es/docs/checkout-pro/additional-content/credentials)) |

Después de editar `.env`, volver a ejecutar `./start-demo.sh`.

El envío de correo, el login con Google y el pago no los probé con credenciales en un clon nuevo. De Google comprobé que la API pide ese URI de redireccionamiento.

## Variables de entorno

Todas están en [`.env.example`](../.env.example), con valores que alcanzan para la demo.

| Variables | Para qué |
|---|---|
| `DB_NAME`, `DB_USER`, `DB_PASSWORD` | PostgreSQL |
| `MINIO_USER`, `MINIO_PASSWORD`, `MINIO_BUCKET`, `MINIO_PUBLIC_URL` | MinIO y la URL pública de las imágenes |
| `JWT_SECRET`, `JWT_EXPIRY_MS`, `REFRESH_TOKEN_EXPIRY_MS` | Firma y duración de los tokens. `JWT_SECRET` necesita al menos 32 caracteres |
| `EMAIL_SMTP_HOST`, `EMAIL_SMTP_PORT`, `EMAIL_USERNAME`, `EMAIL_PASSWORD` | Correo. Vacíos en la demo |
| `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_SECRET` | Login con Google |
| `MP_ACCESS_TOKEN`, `MP_SANDBOX`, `MP_BACK_URL_BASE` | Mercado Pago |
| `CORS_ALLOWED_ORIGINS` | Orígenes permitidos |
| `GRAFANA_USER`, `GRAFANA_PASSWORD` | Usuario de Grafana |

`LOG_CODES_WITHOUT_SMTP`, `DEMO_SEED_ACCOUNT` y `DEMO_ACCOUNT_PASSWORD` no van en `.env`. Las pone [`docker-compose.demo.yml`](../docker-compose.demo.yml).

## MinIO

Usa imágenes archivadas de MinIO (bitnamilegacy) porque las oficiales ya no se publican en Docker Hub; alcanzan para probarlo en local.

## Problemas frecuentes

| Síntoma | Qué pasa |
|---|---|
| La primera vez tarda mucho y la API figura como `starting` | Está bajando las imágenes de las cartas. Hay que esperar a `cards loaded successfully` en el log |
| `502 Bad Gateway` después de recrear solo la API | Nginx se quedó con la dirección anterior del contenedor. Se arregla con `docker restart codemon_front` |
| El código de 2FA no aparece en el log | `EMAIL_USERNAME` tiene un valor, o está puesto el overlay de Mailpit. En el primer caso el código se manda por correo; en el segundo, llega al buzón |
| Con correo real configurado, `demo` y `master` no pueden pasar el 2FA | Sus direcciones son inventadas y el mail no llega a ningún lado. Hay que dejar `EMAIL_USERNAME` vacío o usar Mailpit |
| Una variable vacía del `.env` toma un valor raro | Un comentario en la misma línea que una variable vacía pasa a ser su valor. Los comentarios van en una línea aparte |
| `./start-demo.sh` no corre en PowerShell | Es un script de Bash. Se usa Git Bash, WSL o el comando de PowerShell de [Arranque](#arranque) |
