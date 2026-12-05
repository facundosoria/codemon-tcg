package ar.edu.utn.frc.tup.piii.game.persistence;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.game.engine.port.MatchClosurePort;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.progression.ExperienceTransaction;
import ar.edu.utn.frc.tup.piii.game.progression.ExperienceTransactionRepository;
import ar.edu.utn.frc.tup.piii.game.progression.PlayerMatchResult;
import ar.edu.utn.frc.tup.piii.game.progression.ProgressionCalculator;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import ar.edu.utn.frc.tup.piii.lobby.entity.SkillRating;
import ar.edu.utn.frc.tup.piii.lobby.repository.SkillRatingRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchClosureAdapter implements MatchClosurePort {

    /**
     * How many of the most recent snapshots to keep for a finished game. The
     * engine no longer needs them once the match is closed; we retain a small
     * tail purely so that we can inspect the final state if a post-mortem is
     * ever needed.
     */
    private static final int FINISHED_GAME_SNAPSHOT_TAIL = 3;

    private final GameRepository gameRepository;
    private final UserRepository userRepository;
    private final SkillRatingRepository skillRatingRepository;
    private final ExperienceTransactionRepository experienceTransactionRepository;
    private final JdbcTemplate jdbcTemplate;
    private final GameStateSnapshotRepository snapshotRepository;

    private final CodemonMetrics metrics;

    @Override
    @Transactional
    public Map<Long, PlayerMatchResult> closeMatch(
        Long gameId,
        Long winnerId,
        Long loserId,
        String matchType,
        boolean suddenDeath,
        String endReason,
        Map<Long, Integer> koExperienceByPlayerId
    ) {
        Game game = gameRepository.findByIdForUpdate(gameId)
            .orElseThrow(() -> new EntityNotFoundException("Game not found: " + gameId));

        if ("FINISHED".equals(game.getStatus())) {
            return loadExistingResults(gameId, winnerId, loserId);
        }

        User winner = findUser(winnerId, "Winner");
        User loser = findUser(loserId, "Loser");

        game.setStatus("FINISHED");
        game.setWinnerId(winnerId);
        game.setEndedAt(LocalDateTime.now(ZoneOffset.UTC));
        game.setEndReason(endReason == null || endReason.isBlank() ? "TIMEOUT" : endReason);
        game.setNextTimeoutAt(null);
        game.setDisconnectedPlayerId(null);
        game.setDisconnectStartedAt(null);
        gameRepository.save(game);

        pruneOldSnapshots(gameId);

        winner.setWins(winner.getWins() + 1);
        loser.setLosses(loser.getLosses() + 1);

        SkillRating winnerRating = null;
        SkillRating loserRating = null;
        int winnerRatingBefore = currentRatingFor(winnerId);
        int loserRatingBefore = currentRatingFor(loserId);
        if ("QUEUE".equals(matchType)) {
            winnerRating = getOrCreateRating(winnerId);
            loserRating = getOrCreateRating(loserId);
            winnerRatingBefore = winnerRating.getCurrentRating();
            loserRatingBefore = loserRating.getCurrentRating();
            updateRankedRatings(winnerRating, loserRating);
        }

        Map<Long, PlayerMatchResult> results = new LinkedHashMap<>();
        addHumanResult(results, game, matchType, winner, true, winnerRatingBefore,
            winnerRating == null ? winnerRatingBefore : winnerRating.getCurrentRating(), koExperienceByPlayerId);
        addHumanResult(results, game, matchType, loser, false, loserRatingBefore,
            loserRating == null ? loserRatingBefore : loserRating.getCurrentRating(), koExperienceByPlayerId);

        userRepository.save(winner);
        userRepository.save(loser);

        if ("QUEUE".equals(matchType)) {
            refreshLeaderboardAfterCommit(gameId);
        }

        Duration duration = game.getStartedAt() != null
            ? Duration.between(game.getStartedAt(), game.getEndedAt())
            : Duration.ZERO;
        metrics.recordGameFinished(duration);


        log.info("Game {} closed: winner={} loser={} matchType={}", gameId, winnerId, loserId, matchType);
        return results;
    }

    /**
     * The view must be refreshed once the new ratings are committed: running it
     * inside the closing transaction happens before JPA flushes them, so the
     * leaderboard would keep the previous ELO.
     */
    private void refreshLeaderboardAfterCommit(Long gameId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            refreshLeaderboard(gameId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                refreshLeaderboard(gameId);
            }
        });
    }

    /** Best-effort: a failed refresh must not break an already closed match. */
    private void refreshLeaderboard(Long gameId) {
        try {
            jdbcTemplate.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY leaderboard");
        } catch (RuntimeException ex) {
            log.warn("Leaderboard refresh failed after closing game {}", gameId, ex);
        }
    }

    private User findUser(Long userId, String label) {
        return userRepository.findByIdForUpdate(userId)
            .orElseThrow(() -> new EntityNotFoundException(label + " not found: " + userId));
    }

    private SkillRating getOrCreateRating(Long userId) {
        return skillRatingRepository.findByUserId(userId).orElseGet(() ->
            SkillRating.builder()
                .userId(userId)
                .currentRating(ProgressionCalculator.INITIAL_RATING)
                .peakRating(ProgressionCalculator.INITIAL_RATING)
                .wins(0)
                .losses(0)
                .totalGames(0)
                .updatedAt(LocalDateTime.now(ZoneOffset.UTC))
                .build()
        );
    }

    private void updateRankedRatings(SkillRating winner, SkillRating loser) {
        ProgressionCalculator.RatingChange change = ProgressionCalculator.calculateWinnerRating(
            winner.getCurrentRating(),
            loser.getCurrentRating()
        );
        winner.setCurrentRating(change.winnerRating());
        winner.setPeakRating(Math.max(winner.getPeakRating(), change.winnerRating()));
        winner.setWins(winner.getWins() + 1);
        winner.setTotalGames(winner.getTotalGames() + 1);
        winner.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));

        loser.setCurrentRating(change.loserRating());
        loser.setPeakRating(Math.max(loser.getPeakRating(), change.loserRating()));
        loser.setLosses(loser.getLosses() + 1);
        loser.setTotalGames(loser.getTotalGames() + 1);
        loser.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));

        skillRatingRepository.save(winner);
        skillRatingRepository.save(loser);
    }

    private void addHumanResult(
        Map<Long, PlayerMatchResult> results,
        Game game,
        String matchType,
        User user,
        boolean won,
        int ratingBefore,
        int ratingAfter,
        Map<Long, Integer> koExperienceByPlayerId
    ) {
        if ("PVE".equals(matchType) && user.getId().equals(game.getPlayer2Id())) {
            return;
        }

        ExperienceTransaction existing = experienceTransactionRepository
            .findByUserIdAndGameId(user.getId(), game.getId())
            .orElse(null);
        if (existing != null) {
            results.put(user.getId(), toResult(existing));
            return;
        }

        int baseXp = ProgressionCalculator.baseXp(matchType, won, game.getEndReason());
        int koXp = koExperienceByPlayerId == null
            ? 0
            : Math.max(0, koExperienceByPlayerId.getOrDefault(user.getId(), 0));
        int requestedXp = baseXp + koXp;

        LocalDate utcDate = LocalDate.now(ZoneOffset.UTC);
        LocalDateTime dayStart = utcDate.atStartOfDay();
        long alreadyEarned = experienceTransactionRepository.sumAppliedXpForDay(
            user.getId(),
            dayStart,
            dayStart.plusDays(1)
        );
        int awardedXp = (int) Math.min(requestedXp,
            Math.max(0, ProgressionCalculator.DAILY_XP_CAP - alreadyEarned));

        long experienceBefore = user.getExperienceTotal();
        long experienceAfter = experienceBefore + awardedXp;
        int levelBefore = ProgressionCalculator.levelFor(experienceBefore);
        int levelAfter = ProgressionCalculator.levelFor(experienceAfter);
        int dailyXp = (int) Math.min(ProgressionCalculator.DAILY_XP_CAP, alreadyEarned + awardedXp);

        ExperienceTransaction transaction = ExperienceTransaction.builder()
            .userId(user.getId())
            .gameId(game.getId())
            .matchType(matchType)
            .result(won ? "WIN" : "LOSS")
            .baseXp(baseXp)
            .koXp(koXp)
            .requestedXp(requestedXp)
            .appliedXp(awardedXp)
            .experienceBefore(experienceBefore)
            .experienceAfter(experienceAfter)
            .levelBefore(levelBefore)
            .levelAfter(levelAfter)
            .dailyEarnedAfter(dailyXp)
            .ratingBefore(ratingBefore)
            .ratingAfter(ratingAfter)
            .leagueBefore(ProgressionCalculator.leagueFor(ratingBefore))
            .leagueAfter(ProgressionCalculator.leagueFor(ratingAfter))
            .build();
        experienceTransactionRepository.save(transaction);
        user.setExperienceTotal(experienceAfter);
        results.put(user.getId(), toResult(transaction));
    }

    private int currentRatingFor(Long userId) {
        return skillRatingRepository.findByUserId(userId)
            .map(SkillRating::getCurrentRating)
            .orElse(ProgressionCalculator.INITIAL_RATING);
    }

    private Map<Long, PlayerMatchResult> loadExistingResults(Long gameId, Long winnerId, Long loserId) {
        Map<Long, PlayerMatchResult> results = new LinkedHashMap<>();
        experienceTransactionRepository.findByUserIdAndGameId(winnerId, gameId)
            .map(this::toResult)
            .ifPresent(result -> results.put(winnerId, result));
        experienceTransactionRepository.findByUserIdAndGameId(loserId, gameId)
            .map(this::toResult)
            .ifPresent(result -> results.put(loserId, result));
        return results;
    }

    /**
     * Best-effort: never let snapshot pruning break match closure. If the
     * DELETE fails (lock contention, transient DB error) the row stays and the
     * next scheduled cleanup — if we ever add one — will catch it.
     */
    private void pruneOldSnapshots(Long gameId) {
        try {
            int deleted = snapshotRepository.deleteOldSnapshotsKeepingLatest(
                gameId, FINISHED_GAME_SNAPSHOT_TAIL);
            if (deleted > 0) {
                log.debug("Pruned {} old snapshots for finished game {}", deleted, gameId);
            }
        } catch (RuntimeException ex) {
            log.warn("Snapshot pruning failed for game {}: {}", gameId, ex.getMessage());
        }
    }

    private PlayerMatchResult toResult(ExperienceTransaction transaction) {
        return new PlayerMatchResult(
            transaction.getUserId(),
            transaction.getResult(),
            transaction.getRatingBefore(),
            transaction.getRatingAfter(),
            transaction.getLeagueBefore(),
            transaction.getLeagueAfter(),
            transaction.getBaseXp(),
            transaction.getKoXp(),
            transaction.getRequestedXp(),
            transaction.getAppliedXp(),
            transaction.getDailyEarnedAfter(),
            ProgressionCalculator.DAILY_XP_CAP,
            transaction.getExperienceBefore(),
            transaction.getExperienceAfter(),
            transaction.getLevelBefore(),
            transaction.getLevelAfter()
        );
    }
}
