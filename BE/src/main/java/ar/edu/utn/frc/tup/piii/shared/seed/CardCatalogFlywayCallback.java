package ar.edu.utn.frc.tup.piii.shared.seed;

import ar.edu.utn.frc.tup.piii.shared.seed.dto.CardSeedDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

/**
 * Flyway callback that seeds cards_catalog with minimal data before any migration runs.
 *
 * Problem: V12__seed_cards.sql is a placeholder (no-op); cards are seeded by CardSeedRunner
 * which runs AFTER all Flyway migrations. But V53 inserts attack_effects rows with a FK to
 * cards_catalog — on a fresh DB those cards don't exist yet and Flyway fails.
 *
 * Solution: Before each migration, if cards_catalog exists and is empty, insert the 146 cards
 * with only the required columns (id, name, number, supertype) and null image URLs.
 * CardSeedRunner later detects the null images and runs the full seed (including MinIO upload).
 *
 * Spring Boot auto-registers beans implementing Callback with Flyway.
 */
@Component
@Profile("!test")
@Slf4j
public class CardCatalogFlywayCallback implements Callback {

    private final Resource cardsJson;
    private final ObjectMapper objectMapper;
    private boolean seeded = false;

    public CardCatalogFlywayCallback(
            @Value("classpath:seed/cards.json") Resource cardsJson,
            ObjectMapper objectMapper) {
        this.cardsJson = cardsJson;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getCallbackName() {
        return CardCatalogFlywayCallback.class.getSimpleName();
    }

    @Override
    public boolean supports(Event event, Context context) {
        return Event.BEFORE_EACH_MIGRATE.equals(event);
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return true;
    }

    @Override
    public void handle(Event event, Context context) {
        if (seeded) return;
        Connection conn = context.getConnection();
        try {
            if (!tableExists(conn) || !isEmpty(conn)) return;
            log.info("[Flyway] cards_catalog empty — pre-seeding card stubs so FK constraints pass...");
            insertStubs(conn);
            seeded = true;
            log.info("[Flyway] cards_catalog pre-seeded. CardSeedRunner will upload images to MinIO on startup.");
        } catch (Exception ex) {
            log.error("[Flyway] Failed to pre-seed cards_catalog: {}", ex.getMessage());
        }
    }

    private boolean tableExists(Connection conn) {
        try (ResultSet rs = conn.getMetaData().getTables(null, null, "cards_catalog", new String[]{"TABLE"})) {
            return rs.next();
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isEmpty(Connection conn) throws Exception {
        try (ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM cards_catalog")) {
            rs.next();
            return rs.getInt(1) == 0;
        }
    }

    private void insertStubs(Connection conn) throws Exception {
        List<CardSeedDto> cards = objectMapper.readValue(
            cardsJson.getInputStream(),
            new TypeReference<List<CardSeedDto>>() { }
        );

        // Insert only the NOT-NULL required columns; image URLs are intentionally null
        // so CardSeedRunner can detect and fill them (with MinIO upload) on startup.
        String sql = "INSERT INTO cards_catalog (id, name, number, supertype) "
                   + "VALUES (?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (CardSeedDto card : cards) {
                ps.setString(1, card.id());
                ps.setString(2, card.name());
                ps.setString(3, card.number());
                ps.setString(4, card.supertype());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        log.debug("[Flyway] Inserted {} card stubs into cards_catalog.", cards.size());
    }
}
