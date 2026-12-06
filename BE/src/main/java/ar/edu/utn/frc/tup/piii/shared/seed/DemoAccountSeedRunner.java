package ar.edu.utn.frc.tup.piii.shared.seed;

import ar.edu.utn.frc.tup.piii.auth.DefaultAvatars;
import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.cards.repository.CardRepository;
import ar.edu.utn.frc.tup.piii.decks.service.DeckService;
import ar.edu.utn.frc.tup.piii.shop.dto.BoosterPackResponse;
import ar.edu.utn.frc.tup.piii.shop.service.ShopService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Crea la cuenta {@code demo} para probar el juego en local sin registrarse.
 *
 * <p>Solo existe si {@code codemon.demo.seed-account} es {@code true}, y eso lo pone
 * únicamente {@code docker-compose.demo.yml}. Por defecto está apagado, así que en el
 * servidor y en producción el bean no se registra.
 *
 * <p>No toca la autenticación: la cuenta nace con el correo verificado y entra por el
 * login normal (2FA incluido). Usa los mismos servicios que el registro y la tienda:
 * mazos iniciales con {@link DeckService} y sobres con {@link ShopService}, que descuenta
 * las monedas y carga la colección.
 *
 * <p>Es idempotente: si ya hay un usuario con ese nombre o ese correo, no hace nada.
 * Corre después de los seeds de cartas, mazos y sobres.
 */
@Component
@Order(5)
@ConditionalOnProperty(name = "codemon.demo.seed-account", havingValue = "true")
@Slf4j
public class DemoAccountSeedRunner implements CommandLineRunner {

    static final String USERNAME = "demo";
    static final String EMAIL = "cuenta.demo@codemon.local";
    static final long INITIAL_COINS = 25_000L;

    private final UserRepository userRepository;
    private final CardRepository cardRepository;
    private final DeckService deckService;
    private final ShopService shopService;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;
    private final String password;

    public DemoAccountSeedRunner(UserRepository userRepository,
                                 CardRepository cardRepository,
                                 DeckService deckService,
                                 ShopService shopService,
                                 PasswordEncoder passwordEncoder,
                                 TransactionTemplate transactionTemplate,
                                 @Value("${codemon.demo.account-password:}") String password) {
        this.userRepository = userRepository;
        this.cardRepository = cardRepository;
        this.deckService = deckService;
        this.shopService = shopService;
        this.passwordEncoder = passwordEncoder;
        this.transactionTemplate = transactionTemplate;
        this.password = password;
    }

    @Override
    public void run(String... args) {
        if (password == null || password.isBlank()) {
            log.warn("Cuenta demo: falta codemon.demo.account-password, no se crea.");
            return;
        }
        if (userRepository.existsByUsername(USERNAME) || userRepository.existsByEmail(EMAIL)) {
            log.info("Cuenta demo: ya existe, no se modifica.");
            return;
        }
        if (cardRepository.count() == 0) {
            log.warn("Cuenta demo: el catálogo de cartas está vacío, no se crea.");
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> createAccount());
        } catch (RuntimeException e) {
            // Un fallo acá no tiene que impedir que la API arranque.
            log.error("Cuenta demo: no se pudo crear ({}).", e.getMessage());
        }
    }

    private void createAccount() {
        User user = userRepository.save(User.builder()
                .username(USERNAME)
                .email(EMAIL)
                .passwordHash(passwordEncoder.encode(password))
                .emailVerified(true)
                .virtualCurrencyBalance(INITIAL_COINS)
                .avatarUrl(DefaultAvatars.random())
                .build());

        deckService.assignStarterDecksToUser(user.getId());

        // Un sobre de cada tipo del set: deja cartas en la colección y movimientos en la billetera.
        List<BoosterPackResponse> packs = shopService.getPacks().stream()
                .filter(pack -> pack.elementType() == null)
                .toList();
        for (BoosterPackResponse pack : packs) {
            shopService.openPack(pack.id(), user.getId());
        }

        log.info("Cuenta demo creada: usuario '{}', 3 mazos iniciales y {} sobres abiertos.",
                USERNAME, packs.size());
    }
}
