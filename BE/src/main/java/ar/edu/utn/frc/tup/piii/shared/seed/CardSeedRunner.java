package ar.edu.utn.frc.tup.piii.shared.seed;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.cards.repository.CardRepository;
import ar.edu.utn.frc.tup.piii.shared.seed.dto.CardSeedDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Seeds the cards_catalog table from classpath:seed/cards.json (146 XY1 cards).
 * Runs only once — idempotent if cards already exist.
 * Excluded from the "test" profile to avoid hitting the DB in unit/integration tests.
 *
 * When MinIO is enabled, images are downloaded from pokemontcg.io in parallel and
 * uploaded to MinIO. Already-uploaded images are skipped on partial reruns.
 */
@Component
@Order(1)
@Profile("!test")
@Slf4j
@RequiredArgsConstructor
public class CardSeedRunner implements CommandLineRunner {

    private static final int LOG_INTERVAL = 10;
    private static final int RETRY_COUNT = 3;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int IMAGE_THREADS = 20;

    @Value("classpath:seed/cards.json")
    private Resource cardsJson;

    @Value("${codemon.minio.enabled:false}")
    private boolean minioEnabled;

    private final CardRepository cardRepository;
    private final MinioService minioService;
    private final ObjectMapper objectMapper;

    @Override
    public void run(String... args) throws Exception {
        List<CardSeedDto> dtos = objectMapper.readValue(
            cardsJson.getInputStream(),
            new TypeReference<List<CardSeedDto>>() { }
        );
        int expectedCount = dtos.size();

        long currentCount = cardRepository.count();
        if (currentCount == expectedCount) {
            long nullImages = cardRepository.countByImageSmallUrlIsNull();
            if (nullImages == 0) {
                log.info("Cards already seeded ({} cards) — skipping.", expectedCount);
                return;
            }
            // Cards were pre-seeded by CardCatalogFlywayCallback (stubs with null images).
            // Run full seed to fill all fields and upload images to MinIO.
            log.info("cards_catalog has {} stubs with null images — running full seed...", nullImages);
        } else {
            log.warn("Card count mismatch: DB has {}, expected {}. Upserting all cards from JSON...",
                currentCount, expectedCount);
        }

        if (minioEnabled) {
            log.info("MinIO enabled — downloading images in parallel ({} threads).", IMAGE_THREADS);
        }

        RestTemplate restTemplate = buildRestTemplate();
        AtomicInteger done = new AtomicInteger(0);
        ExecutorService executor = Executors.newFixedThreadPool(IMAGE_THREADS);

        try {
            List<CompletableFuture<Void>> futures = dtos.stream()
                .map(dto -> CompletableFuture.runAsync(() -> {
                    try {
                        Card card = mapToEntity(dto, restTemplate);
                        cardRepository.save(card);
                        int n = done.incrementAndGet();
                        if (n % LOG_INTERVAL == 0) {
                            log.info("Seeded {}/{} cards", n, expectedCount);
                        }
                    } catch (Exception ex) {
                        log.warn("Failed to seed card {}: {}", dto.id(), ex.getMessage());
                    }
                }, executor))
                .toList();

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        } finally {
            executor.shutdown();
        }

        log.info("{} cards loaded successfully.", expectedCount);
    }

    private Card mapToEntity(CardSeedDto dto, RestTemplate restTemplate) {
        String smallUrl = resolveImageUrl(dto, restTemplate, true);
        String largeUrl = resolveImageUrl(dto, restTemplate, false);

        return Card.builder()
            .id(dto.id())
            .name(dto.name())
            .supertype(dto.supertype())
            .subtypes(dto.subtypes())
            .hp(dto.hp())
            .types(dto.types())
            .evolvesFrom(dto.evolvesFrom())
            .evolvesTo(dto.evolvesTo())
            .attacks(toJsonNode(dto.attacks()))
            .weaknesses(toJsonNode(dto.weaknesses()))
            .resistances(toJsonNode(dto.resistances()))
            .abilities(toJsonNode(dto.abilities()))
            .rules(toJsonNode(dto.rules()))
            .legalities(toJsonNode(dto.legalities()))
            .retreatCost(dto.retreatCost())
            .convertedRetreatCost(dto.convertedRetreatCost())
            .number(dto.number())
            .artist(dto.artist())
            .rarity(dto.rarity())
            .nationalPokedexNumbers(dto.nationalPokedexNumbers())
            .imageSmallUrl(smallUrl)
            .imageLargeUrl(largeUrl)
            .energyProfile(dto.energyProfile() != null ? objectMapper.valueToTree(dto.energyProfile()) : null)
            .build();
    }

    private String resolveImageUrl(CardSeedDto dto, RestTemplate restTemplate, boolean small) {
        if (dto.images() == null) {
            return null;
        }
        String externalUrl = small ? dto.images().small() : dto.images().large();
        if (externalUrl == null) {
            return null;
        }
        if (!minioEnabled) {
            return externalUrl;
        }
        String objectName = small
            ? dto.id().split("-")[0] + "/small/" + dto.id() + ".png"
            : dto.id().split("-")[0] + "/large/" + dto.id() + ".png";

        // Skip download if image is already in MinIO (partial reseed scenario)
        if (minioService.objectExists(objectName)) {
            return minioService.getPublicUrl(objectName);
        }

        byte[] imageBytes = downloadWithRetry(restTemplate, externalUrl);
        if (imageBytes == null) {
            log.warn("Could not download image for {} — using external URL as fallback", dto.id());
            return externalUrl;
        }
        String uploaded = minioService.uploadFile(objectName, imageBytes, "image/png");
        return uploaded != null ? uploaded : externalUrl;
    }

    private byte[] downloadWithRetry(RestTemplate restTemplate, String url) {
        for (int attempt = 1; attempt <= RETRY_COUNT; attempt++) {
            try {
                return restTemplate.getForObject(url, byte[].class);
            } catch (Exception ex) {
                log.debug("Download attempt {}/{} failed for {}: {}", attempt, RETRY_COUNT, url, ex.getMessage());
            }
        }
        return null;
    }

    private JsonNode toJsonNode(Object value) {
        if (value == null) {
            return objectMapper.createArrayNode();
        }
        return objectMapper.valueToTree(value);
    }

    private RestTemplate buildRestTemplate() {
        org.springframework.http.client.SimpleClientHttpRequestFactory factory =
            new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(CONNECT_TIMEOUT_MS);
        return new RestTemplate(factory);
    }
}
