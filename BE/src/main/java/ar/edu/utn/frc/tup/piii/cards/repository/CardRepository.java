package ar.edu.utn.frc.tup.piii.cards.repository;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Spring Data JPA repository for Card entities.
 * Supports paginated search with optional filters: name (ILIKE), supertype, rarity, type (array).
 */
public interface CardRepository extends JpaRepository<Card, String> {

    /**
     * Finds cards matching all provided optional filters.
     * Null parameters are treated as "no filter" (match all).
     *
     * @param name      partial name match (case-insensitive), or null
     * @param supertype exact supertype match, or null
     * @param rarity    exact rarity match, or null
     * @param type      energy type that must appear in the types[] array, or null
     * @param pageable  pagination and sorting
     * @return page of matching cards
     */
    @Query(
        value = "SELECT * FROM cards_catalog "
            + "WHERE (CAST(:name AS text) IS NULL OR LOWER(name) LIKE LOWER('%' || :name || '%')) "
            + "AND (CAST(:supertype AS text) IS NULL OR supertype = :supertype) "
            + "AND (CAST(:rarity AS text) IS NULL OR rarity = :rarity) "
            + "AND (CAST(:type AS text) IS NULL OR :type = ANY(types))",
        countQuery = "SELECT COUNT(*) FROM cards_catalog "
            + "WHERE (CAST(:name AS text) IS NULL OR LOWER(name) LIKE LOWER('%' || :name || '%')) "
            + "AND (CAST(:supertype AS text) IS NULL OR supertype = :supertype) "
            + "AND (CAST(:rarity AS text) IS NULL OR rarity = :rarity) "
            + "AND (CAST(:type AS text) IS NULL OR :type = ANY(types))",
        nativeQuery = true
    )
    Page<Card> findAllWithFilters(@Param("name") String name,
                                  @Param("supertype") String supertype,
                                  @Param("rarity") String rarity,
                                  @Param("type") String type,
                                  Pageable pageable);

    /**
     * Finds all cards in the catalog with optional filters and collection ownership filter.
     * Returns cards with their quantity (0 if not owned).
     *
     * @param collectionFilter 'all', 'owned' (quantity > 0), or 'missing' (quantity IS NULL or 0)
     * @param name            partial name match, or null
     * @param supertype       exact supertype match, or null
     * @param pageable        pagination and sort by name ASC
     * @return page of cards
     */
    @Query(
        value = "SELECT c.* FROM cards_catalog c "
            + "LEFT JOIN user_collection uc ON uc.card_id = c.id AND uc.user_id = :userId "
            + "WHERE (CAST(:name AS text) IS NULL OR LOWER(c.name) LIKE LOWER('%' || :name || '%')) "
            + "AND (CAST(:supertype AS text) IS NULL OR c.supertype = :supertype) "
            + "AND (:collectionFilter = 'all' OR :collectionFilter = 'owned' AND uc.quantity > 0 OR :collectionFilter = 'missing' AND (uc.quantity IS NULL OR uc.quantity = 0))",
        countQuery = "SELECT COUNT(*) FROM cards_catalog c "
            + "LEFT JOIN user_collection uc ON uc.card_id = c.id AND uc.user_id = :userId "
            + "WHERE (CAST(:name AS text) IS NULL OR LOWER(c.name) LIKE LOWER('%' || :name || '%')) "
            + "AND (CAST(:supertype AS text) IS NULL OR c.supertype = :supertype) "
            + "AND (:collectionFilter = 'all' OR :collectionFilter = 'owned' AND uc.quantity > 0 OR :collectionFilter = 'missing' AND (uc.quantity IS NULL OR uc.quantity = 0))",
        nativeQuery = true
    )
    Page<Card> findAllForCollection(@Param("userId") Long userId,
                                    @Param("collectionFilter") String collectionFilter,
                                    @Param("name") String name,
                                    @Param("supertype") String supertype,
                                    Pageable pageable);

    @Query(value = "SELECT * FROM cards_catalog WHERE supertype IN ('Pokémon', 'Pokemon') AND 'Basic' = ANY(subtypes)", nativeQuery = true)
    List<Card> findBasicPokemonCards();

    @Query(value = "SELECT * FROM cards_catalog WHERE supertype IN ('Pokémon', 'Pokemon') AND 'Basic' = ANY(subtypes) AND :type = ANY(types)", nativeQuery = true)
    List<Card> findBasicPokemonCardsByType(@Param("type") String type);

    @Query(value = "SELECT * FROM cards_catalog WHERE supertype = 'Energy' AND 'Basic' = ANY(subtypes)", nativeQuery = true)
    List<Card> findBasicEnergyCards();

    @Query(value = "SELECT c.rarity, COUNT(*) FROM cards_catalog c "
            + "JOIN user_collection uc ON uc.card_id = c.id AND uc.user_id = :userId "
            + "GROUP BY c.rarity",
            nativeQuery = true)
    List<Object[]> countByRarityForUser(@Param("userId") Long userId);

    @Query(value = "SELECT c.supertype, COUNT(*) FROM cards_catalog c "
            + "JOIN user_collection uc ON uc.card_id = c.id AND uc.user_id = :userId "
            + "GROUP BY c.supertype",
            nativeQuery = true)
    List<Object[]> countBySupertypeForUser(@Param("userId") Long userId);

    @Query(value = "SELECT COUNT(*)::text || '-' || COALESCE(EXTRACT(EPOCH FROM MAX(created_at))::bigint::text, '0') FROM cards_catalog", nativeQuery = true)
    String catalogFingerprint();

    long countByImageSmallUrlIsNull();

    @Query(value = "SELECT c.types[1], COUNT(*) FROM cards_catalog c "
            + "JOIN user_collection uc ON uc.card_id = c.id AND uc.user_id = :userId "
            + "WHERE c.types IS NOT NULL AND array_length(c.types, 1) > 0 "
            + "GROUP BY c.types[1]",
            nativeQuery = true)
    List<Object[]> countByFirstTypeForUser(@Param("userId") Long userId);
}
