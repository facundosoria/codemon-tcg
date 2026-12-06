# Tienda, colección, mazos y pagos

[← README](../README.md)

## Mercado Pago

Código: [`shop`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shop) ([`MpPaymentController`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shop/controller/MpPaymentController.java), [`MpPaymentServiceImpl`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shop/service/MpPaymentServiceImpl.java)) y [`features/shop`](../FE/src/app/features/shop). Usa el SDK de Java y funciona en **sandbox** (`MP_SANDBOX=true`).

| Paquete | Monedas | Precio de prueba |
|---|---|---|
| Starter | 1.000 | $1 ARS |
| Standard | 10.000 | $10 ARS |
| Premium | 130.000 | $100 ARS |

![Paquetes de monedas](media/monedas.gif)

### Flujo

```mermaid
sequenceDiagram
    actor U as Usuario
    participant F as Angular
    participant A as API
    participant DB as PostgreSQL
    participant MP as Mercado Pago

    U->>F: Comprar
    F->>F: abre una pestaña en blanco (evita el bloqueador)
    F->>A: POST /api/payments/preference
    A->>DB: mp_payments PENDING
    A->>MP: crea la preferencia (external_reference = id local, back_urls)
    A->>DB: guarda el id de la preferencia
    A-->>F: checkoutUrl y localPaymentId
    F->>MP: la pestaña navega al checkout
    U->>MP: paga
    loop cada 3 s mientras dura el checkout
        F->>A: POST /api/payments/confirm-pending
        A->>MP: busca pagos por external_reference
        A-->>F: 404 si todavía no hay pago
    end
    A->>MP: consulta el pago por id
    alt approved
        A->>DB: UPDATE a APPROVED solo si no lo estaba
        A->>DB: si cambió la fila, suma el saldo y escribe wallet_transactions
    else otro estado
        A->>DB: UPDATE a REJECTED solo si no estaba APPROVED
    end
    A-->>F: 200
    F->>A: pide el saldo nuevo
    opt notificación de Mercado Pago, si está configurada
        MP->>A: POST /api/payments/webhook
        A->>MP: consulta el pago por id
    end
```

### Decisiones

- **Nunca se acredita por lo que diga el cliente o la notificación.** El sondeo, la confirmación por `payment_id` y el webhook terminan en `handleWebhook`, que le pregunta el estado a Mercado Pago.
- **Cada pago se acredita una sola vez.** El paso a `APPROVED` es un `UPDATE` condicionado a que el registro no lo esté. Solo quien modifica la fila acredita, y lo hace en la misma transacción. Además `mp_payment_id` es único en la base (migración V61).
- **Entorno local.** Mercado Pago no puede llamar a `localhost`, por eso el front sondea. La preferencia no define `notification_url`, así que el webhook depende de la configuración de la cuenta.
- **Vuelta desde el checkout.** Las `back_urls` apuntan a `/shop`, pero la tienda está en `/launcher/shop`. Hoy, en local, lo que acredita es el sondeo desde la pestaña original.
- El webhook es público y responde 200 ante notificaciones que no entiende.
- El front deja de sondear si se cierra la pestaña (lo muestra como cancelado) o a los 2 minutos.
- El historial paginado está en `GET /api/payments/history`.

## Economía y apertura de sobres

| Sobre | Precio | Cartas | Composición |
|---|---|---|---|
| XY1 Basic | 500 | 5 | 3 Common, 1 Uncommon, 1 Rare |
| XY1 Holo | 1.000 | 5 | 2 Common, 1 Uncommon, 1 Rare, 1 Rare Holo |
| XY1 EX | 2.000 | 5 | 1 Common, 1 Uncommon, 1 Rare, 1 Rare Holo EX, 1 Rare Ultra |
| Elementales (10 tipos) | 1.500 | 12 | cartas del tipo elegido, más Entrenadores |

No hay probabilidades por ranura. La composición por rareza es **fija**, y dentro de cada rareza se mezcla y se toma sin repetir. En los elementales se mezcla todo el conjunto elegible y se toman 12.

La compra ([`ShopServiceImpl`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shop/service/ShopServiceImpl.java)) es una sola transacción. Verifica el saldo (`402` si no alcanza), lo descuenta, escribe el movimiento en `wallet_transactions`, genera las cartas, las suma a la colección y registra el sobre. Se pueden comprar varios sobres a la vez con un solo débito.

La API tiene además un sobre diario sin costo con espera de 24 h en Redis ([`BoosterPackService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/booster/service/BoosterPackService.java)), que la tienda actual no usa.

En el front, [`pack-opening-overlay`](../FE/src/app/features/shop/components/pack-opening-overlay/pack-opening-overlay.component.ts) maneja la apertura por fases: selección, introducción, apertura, revelado carta por carta con un giro de dos caras, resumen por sobre y resumen total, con sonidos según la rareza.

![Compra de un sobre con confirmación del saldo](media/sobres-compra.gif)

![Revelado de las cinco cartas y resumen del sobre](media/sobres-revelado.gif)

## Colección y mazos

La colección guarda la cantidad de cada carta por usuario, con filtros y estadísticas sobre las 146 del set.

Reglas ([`DeckValidationService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/decks/service/DeckValidationService.java)):

| Regla | Valor |
|---|---|
| Tamaño | exactamente 60 |
| Pokémon Básico | al menos uno |
| Copias por nombre | hasta 4 (las energías básicas no tienen límite) |
| ACE SPEC | como máximo una |

El constructor del front aplica las mismas reglas mientras se arma. Para jugar cualquier modalidad, la API vuelve a validar que el mazo exista, sea del usuario y cumpla las reglas ([`CompetitiveDeckService`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/decks/service/CompetitiveDeckService.java)).

- **Mazos iniciales:** Planta, Fuego y Agua, creados al registrarse ([`StarterDeckFactory`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/decks/service/StarterDeckFactory.java)); las energías básicas completan lo que falte para llegar a 60.
- **Autocompletar:** recorre las cartas disponibles y agrega respetando lo que el usuario tiene y los límites, hasta 60. No busca la mejor combinación.
- El borrador se guarda en el navegador, y se puede copiar un mazo o marcarlo como favorito.

![Constructor de mazos: cartas agregadas con la lista de requisitos](media/mazos-constructor.gif)

![Autocompletado hasta 60 cartas, guardado y borrado de un mazo](media/mazos-guardar.gif)
