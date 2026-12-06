package ar.edu.utn.frc.tup.piii.shared.seed;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.cards.repository.CardRepository;
import ar.edu.utn.frc.tup.piii.decks.service.DeckService;
import ar.edu.utn.frc.tup.piii.shop.dto.BoosterPackResponse;
import ar.edu.utn.frc.tup.piii.shop.service.ShopService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DemoAccountSeedRunnerTest {

    private static final String PASSWORD = "una-clave-de-prueba";
    private static final Long DEMO_ID = 42L;

    @Mock private UserRepository userRepository;
    @Mock private CardRepository cardRepository;
    @Mock private DeckService deckService;
    @Mock private ShopService shopService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final TransactionTemplate transactionTemplate =
            new TransactionTemplate(mock(PlatformTransactionManager.class));

    @BeforeEach
    void setUp() {
        when(cardRepository.count()).thenReturn(146L);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(DEMO_ID);
            return user;
        });
        when(shopService.getPacks()).thenReturn(List.of(
                new BoosterPackResponse(1L, "XY1 Basic", "", 500, 5, null),
                new BoosterPackResponse(2L, "XY1 Holo", "", 1000, 5, null),
                new BoosterPackResponse(3L, "XY1 EX", "", 2000, 5, null),
                new BoosterPackResponse(4L, "Fire", "", 1500, 12, "Fire")));
    }

    private DemoAccountSeedRunner runner(String password) {
        return new DemoAccountSeedRunner(userRepository, cardRepository, deckService, shopService,
                passwordEncoder, transactionTemplate, password);
    }

    @Test
    void createsTheAccountWithCoinsDecksAndPacks() {
        runner(PASSWORD).run();

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        User user = saved.getValue();
        assertThat(user.getUsername()).isEqualTo("demo");
        assertThat(user.getEmail()).isEqualTo("cuenta.demo@codemon.local");
        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.isTwoFactorEnabled()).isFalse();
        assertThat(user.getVirtualCurrencyBalance()).isEqualTo(25_000L);
        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, user.getPasswordHash())).isTrue();

        verify(deckService).assignStarterDecksToUser(DEMO_ID);
        verify(shopService).openPack(1L, DEMO_ID);
        verify(shopService).openPack(2L, DEMO_ID);
        verify(shopService).openPack(3L, DEMO_ID);
        verify(shopService, never()).openPack(4L, DEMO_ID);
    }

    @Test
    void doesNothingWhenTheUsernameAlreadyExists() {
        when(userRepository.existsByUsername("demo")).thenReturn(true);

        runner(PASSWORD).run();

        verifyNothingWasCreated();
    }

    @Test
    void doesNothingWhenTheEmailAlreadyExists() {
        when(userRepository.existsByEmail("cuenta.demo@codemon.local")).thenReturn(true);

        runner(PASSWORD).run();

        verifyNothingWasCreated();
    }

    @Test
    void doesNothingWithoutAPassword() {
        runner(" ").run();
        runner(null).run();

        verifyNothingWasCreated();
    }

    @Test
    void doesNothingWhenTheCatalogIsEmpty() {
        when(cardRepository.count()).thenReturn(0L);

        runner(PASSWORD).run();

        verifyNothingWasCreated();
    }

    @Test
    void aFailureDoesNotStopTheStartup() {
        doThrow(new IllegalStateException("sin cartas")).when(deckService).assignStarterDecksToUser(DEMO_ID);

        runner(PASSWORD).run();

        verify(shopService, never()).openPack(anyLong(), anyLong());
    }

    @Test
    void theBeanOnlyExistsWhenThePropertyIsOn() {
        ApplicationContextRunner context = new ApplicationContextRunner()
                .withUserConfiguration(DemoAccountSeedRunner.class)
                .withBean(UserRepository.class, () -> userRepository)
                .withBean(CardRepository.class, () -> cardRepository)
                .withBean(DeckService.class, () -> deckService)
                .withBean(ShopService.class, () -> shopService)
                .withBean(PasswordEncoder.class, () -> passwordEncoder)
                .withBean(TransactionTemplate.class, () -> transactionTemplate);

        context.run(ctx -> assertThat(ctx).doesNotHaveBean(DemoAccountSeedRunner.class));
        context.withPropertyValues("codemon.demo.seed-account=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(DemoAccountSeedRunner.class));
        context.withPropertyValues("codemon.demo.seed-account=true")
                .run(ctx -> assertThat(ctx).hasSingleBean(DemoAccountSeedRunner.class));
    }

    private void verifyNothingWasCreated() {
        verify(userRepository, never()).save(any(User.class));
        verify(deckService, never()).assignStarterDecksToUser(anyLong());
        verify(shopService, never()).openPack(anyLong(), anyLong());
    }
}
