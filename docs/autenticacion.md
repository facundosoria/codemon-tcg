# Autenticación y sesiones

[← README](../README.md)

Código: [`auth`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth), [`shared/security`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/security), [`features/auth`](../FE/src/app/features/auth).

## Tokens

| | Access token | Refresh token |
|---|---|---|
| Formato | JWT firmado con HMAC (`sub` = id de usuario, `jti` aleatorio) | UUID opaco |
| Vida | 15 min (`JWT_EXPIRY_MS`) | 7 días con "Recordarme"; 30 min sin él |
| En el servidor | no se guarda | solo su hash SHA-256, junto con el `jti` del access vigente |

- [`JwtAuthenticationFilter`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/security/JwtAuthenticationFilter.java) valida la firma, consulta la lista negra en Redis y carga el usuario.
- `POST /api/auth/refresh` emite un access nuevo y actualiza el `jti` asociado; el refresh token no rota.
- `POST /api/auth/logout` revoca el refresh y pone el `jti` del access en la lista negra por el tiempo que le quede.
- En el front, [`jwtInterceptor`](../FE/src/app/features/auth/shared/jwt.interceptor.ts) agrega el encabezado. Ante un 401 intenta un refresh y reintenta una sola vez. También hay un refresh anticipado, antes del vencimiento.
- Las contraseñas se guardan con BCrypt (costo 10).

## Una sola sesión activa

Un login con contraseña (con o sin segundo factor) desplaza las sesiones anteriores del usuario. [`AuthService.displaceExistingSessions`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/AuthService.java) revoca sus refresh tokens con el motivo `DISPLACED` y manda los `jti` a la lista negra con ese mismo motivo.

El dispositivo desplazado se entera en el siguiente request. El filtro responde `401` con `error: SESSION_DISPLACED`, y el interceptor llama a `forceLogout('session_displaced')` en vez de intentar un refresh. En el mismo navegador, abrir una pestaña nueva desplaza a las otras con el evento `storage`. Recargar una pestaña no desplaza a ninguna.

El login con Google o GitHub todavía **no** desplaza sesiones anteriores.

## IPs de confianza

- Tabla `trusted_ips` (migración V42). Cada IP vale **7 días**, y el plazo se renueva en cada ingreso desde ella.
- La IP del registro queda como confiable.
- La IP del cliente la fija el Nginx del stack, que reemplaza `X-Forwarded-For` con la dirección que él ve. La API la toma de la conexión resuelta por Tomcat ([`ClientIp`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/net/ClientIp.java)). Si se pone otro proxy delante, hay que configurar Nginx para que confíe en él.
- Al ingresar con contraseña, se pide segundo factor si el usuario activó el 2FA **o** si la IP no está vigente en la lista.
- El perfil `e2e` pone `codemon.auth.skip-untrusted-ip-2fa` en `true` para las pruebas automatizadas; el valor por defecto es `false`.
- En el modo demo ([`docker-compose.demo.yml`](../docker-compose.demo.yml)) y solo si `EMAIL_USERNAME` está vacío, los códigos de verificación y 2FA se escriben en el log de la API en lugar de enviarse ([cómo entrar](levantar-local.md#entrar-sin-correo)). Por defecto esa opción está en `false`.
- Cada ingreso se registra en `login_events` con IP, método, `User-Agent` y `Accept-Language`.

## Login con 2FA, IP de confianza y desplazamiento

```mermaid
sequenceDiagram
    actor U as Usuario
    participant F as Angular
    participant A as AuthService
    participant DB as PostgreSQL
    participant R as Redis
    participant M as SMTP

    U->>F: usuario y contraseña
    F->>A: POST /api/auth/login
    A->>DB: busca usuario, verifica BCrypt y email verificado
    A->>DB: ¿IP vigente en trusted_ips?
    alt IP confiable y 2FA no activado
        A->>DB: renueva la IP y registra el ingreso
        A->>DB: revoca refresh tokens anteriores (DISPLACED)
        A->>R: lista negra de los jti anteriores (DISPLACED)
        A->>DB: guarda el hash del refresh nuevo
        A-->>F: access + refresh
    else IP nueva o 2FA activado
        A->>DB: guarda desafío (hash del token y del código, 5 min)
        A--)M: código de 6 dígitos (asíncrono)
        A-->>F: verificationToken
        U->>F: código
        F->>A: POST /api/auth/2fa/verify
        A->>DB: valida vencimiento, bloqueo y código
        A->>DB: marca la IP como confiable y registra el ingreso
        A->>DB: revoca refresh tokens anteriores (DISPLACED)
        A->>R: lista negra de los jti anteriores (DISPLACED)
        A-->>F: access + refresh
    end

    Note over F,R: Otro dispositivo con la sesión vieja
    F->>A: request con el access anterior
    A->>R: ¿jti en lista negra?
    A-->>F: 401 SESSION_DISPLACED
```

## Segundo factor por correo

![Pantalla del código](media/2fa-codigo.png)

[`TwoFactorService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/TwoFactorService.java):

- Código de 6 dígitos generado con `SecureRandom`; se guarda hasheado con BCrypt.
- El cliente recibe un token de desafío (UUID) del que el servidor solo guarda el SHA-256.
- Vence a los **5 minutos** y se usa una vez. Hay un desafío por usuario: uno nuevo borra el anterior.
- A los **5 intentos** fallidos el desafío queda bloqueado **15 minutos**. Los intentos se persisten aunque la verificación lance excepción (`noRollbackFor`).
- No hay botón de reenvío para este código. Hay que volver a iniciar sesión.
- El 2FA permanente se activa desde la configuración (`POST /api/users/me/2fa`).

El correo sale con `JavaMailSender` por SMTP con STARTTLS (Gmail en el despliegue), en un método `@Async`. Si el envío falla, queda en el log.

![Mail del código de acceso](media/mail-2fa.png)

Los tres mails de código (2FA, verificación de cuenta y recuperar contraseña) los arma [`EmailService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/EmailService.java) como multipart. La parte HTML sale de [`mail/codigo.html`](../BE/src/main/resources/mail/codigo.html), con tablas y estilos en línea (sin CSS externo ni JS, para que se vea bien en Gmail), y va con una alternativa de texto plano. Están en español. No se guarda el idioma del usuario, así que no hay versión en inglés. El vencimiento que dice el mail sale de las constantes de cada servicio (5 minutos el 2FA, 30 la verificación y la recuperación). Los datos se escapan antes de entrar al HTML.

### Ver los mails en desarrollo

[`docker-compose.mail.yml`](../docker-compose.mail.yml) levanta Mailpit (`axllent/mailpit:v1.34.0`) y reconfigura la API: `EMAIL_SMTP_HOST=mailpit`, puerto `1025`, y `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH` y `..._STARTTLS_ENABLE` en `false` (el `application.yml` los activa para el SMTP real). `EMAIL_USERNAME` pasa a ser `noreply@codemon.local` para que el modo demo no escriba el código en el log. La interfaz está en `http://127.0.0.1:8025`.

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml -f docker-compose.mail.yml --env-file .env up -d --build
```

Este GIF muestra el recorrido con ese buzón.

![Login con 2FA: usuario y contraseña, pantalla del código, el mail en Mailpit y entrada al juego](media/login-2fa.gif)

## Verificación de cuenta y recuperación de contraseña

- Al registrarse llega un código de 6 dígitos que vence a los **30 minutos**; 5 intentos fallidos bloquean 15 minutos.
- Se puede reenviar (`/api/auth/resend-code`) con una espera de **60 s**. Para un correo inexistente o ya verificado responde sin hacer nada, así no revela si existe.
- El login con contraseña se rechaza hasta que el correo esté verificado.
- La recuperación de contraseña usa otro código por correo ([`PasswordResetService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/PasswordResetService.java)).

## Límite de peticiones

[`RateLimitInterceptor`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/ratelimit/RateLimitInterceptor.java) cuenta por IP en Redis. El login admite 10 por minuto y el registro, 5 por minuto. El chat de partida y los mensajes directos tienen su propio límite de uno por segundo.

## OAuth2: Google y GitHub

La API tiene configurados los dos proveedores. El front hoy solo muestra el botón de **Google**, y los archivos de Compose no pasan credenciales de GitHub.

```mermaid
sequenceDiagram
    actor U as Usuario
    participant F as Angular
    participant N as Nginx
    participant A as API (Spring Security)
    participant P as Proveedor
    participant DB as PostgreSQL

    U->>F: botón Google
    F->>N: GET /oauth2/authorization/google
    N->>A: X-Forwarded-Host y X-Forwarded-Port
    A-->>U: redirección con redirect_uri
    U->>P: consentimiento
    P-->>N: GET /login/oauth2/code/google
    N->>A: reenvía el código
    A->>P: canjea el código y pide el perfil
    A->>DB: busca la cuenta vinculada, o por email, o crea el usuario
    A->>DB: confía la IP, registra el ingreso y emite tokens
    A->>A: guarda los tokens en Redis bajo un código (60 s)
    A-->>F: redirección a /auth/callback?code=…
    F->>A: POST /api/auth/oauth2/exchange
    A-->>F: access + refresh (el código se borra)
    F->>A: GET /api/users/me
```

Los tokens no viajan en la URL. El callback lleva un código de un solo uso que dura 60 segundos ([`OAuthCodeService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/OAuthCodeService.java)), y Redis guarda solo su hash como clave.

[`OAuth2UserService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/auth/service/OAuth2UserService.java):

1. Si ya existe la cuenta externa (`provider` + id), entra con ese usuario.
2. Si no, pero hay un usuario con ese correo, vincula la cuenta.
3. Si no hay ninguno, crea el usuario con el correo ya verificado, un nombre único derivado del perfil y los mazos iniciales.

GitHub requiere que la cuenta tenga un correo público. Si algo falla, se vuelve a `/auth/login?error=…`. Este camino no pide segundo factor.

### El arreglo del puerto

Google arma el `redirect_uri` a partir de los encabezados que reenvía el proxy. Nginx mandaba el puerto fijo, así que detrás de `localhost:8088` la URL salía sin puerto y no coincidía con la registrada. Ahora se extrae del `Host`:

```nginx
map $http_host $forwarded_port {
    default   "";
    "~:(\d+)$" $1;
}
proxy_set_header X-Forwarded-Host $http_host;
proxy_set_header X-Forwarded-Port $forwarded_port;
```

Si el `Host` no trae puerto, Nginx no envía el encabezado y Spring usa el del esquema, así que el despliegue en el puerto 80 sigue igual.

## WebSocket

El socket se autentica con el mismo JWT. Ver [tiempo real](juego-y-bots.md#tiempo-real).
