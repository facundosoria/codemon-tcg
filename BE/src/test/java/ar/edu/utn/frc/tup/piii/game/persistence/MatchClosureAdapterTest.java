package ar.edu.utn.frc.tup.piii.game.persistence;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.game.entity.Game;
import ar.edu.utn.frc.tup.piii.game.progression.ExperienceTransaction;
import ar.edu.utn.frc.tup.piii.game.progression.ExperienceTransactionRepository;
import ar.edu.utn.frc.tup.piii.game.progression.PlayerMatchResult;
import ar.edu.utn.frc.tup.piii.game.repository.GameRepository;
import ar.edu.utn.frc.tup.piii.lobby.entity.SkillRating;
import ar.edu.utn.frc.tup.piii.lobby.repository.SkillRatingRepository;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MatchClosureAdapterTest {

    private static final Long GAME_ID = 10L;
    private static final Long WINNER_ID = 1L;
    private static final Long LOSER_ID = 2L;
    private static final String REFRESH_SQL = "REFRESH MATERIALIZED VIEW CONCURRENTLY leaderboard";

    private GameRepository gameRepository;
    private UserRepository userRepository;
    private SkillRatingRepository skillRatingRepository;
    private ExperienceTransactionRepository experienceRepository;
    private JdbcTemplate jdbcTemplate;
    private GameStateSnapshotRepository snapshotRepository;
    private CodemonMetrics metrics;
    private MatchClosureAdapter adapter;

    @BeforeEach
    void setUp() {
        gameRepository = mock(GameRepository.class);
        userRepository = mock(UserRepository.class);
        skillRatingRepository = mock(SkillRatingRepository.class);
        experienceRepository = mock(ExperienceTransactionRepository.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        snapshotRepository = mock(GameStateSnapshotRepository.class);
        metrics = mock(CodemonMetrics.class);
        adapter = new MatchClosureAdapter(
            gameRepository,
            userRepository,
            skillRatingRepository,
            experienceRepository,
            jdbcTemplate,
            snapshotRepository,
            metrics
        );
        ReflectionTestUtils.setField(adapter, "metrics", mock(CodemonMetrics.class));
        when(experienceRepository.findByUserIdAndGameId(any(), any())).thenReturn(Optional.empty());
        when(experienceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(skillRatingRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void rankedMatchUpdatesCanonicalEloAndAwardsBasePlusKoXp() {
        Game game = activeGame("QUEUE");
        User winner = user(WINNER_ID);
        User loser = user(LOSER_ID);
        SkillRating winnerRating = rating(WINNER_ID, 1000);
        SkillRating loserRating = rating(LOSER_ID, 1000);
        when(gameRepository.findByIdForUpdate(GAME_ID)).thenReturn(Optional.of(game));
        when(userRepository.findByIdForUpdate(WINNER_ID)).thenReturn(Optional.of(winner));
        when(userRepository.findByIdForUpdate(LOSER_ID)).thenReturn(Optional.of(loser));
        when(skillRatingRepository.findByUserId(WINNER_ID)).thenReturn(Optional.of(winnerRating));
        when(skillRatingRepository.findByUserId(LOSER_ID)).thenReturn(Optional.of(loserRating));

        Map<Long, PlayerMatchResult> results = adapter.closeMatch(
            GAME_ID, WINNER_ID, LOSER_ID, "QUEUE", false, "PRIZES", Map.of(WINNER_ID, 7, LOSER_ID, 2));

        assertThat(results.get(WINNER_ID).ratingAfter()).isEqualTo(1016);
        assertThat(results.get(LOSER_ID).ratingAfter()).isEqualTo(984);
        assertThat(results.get(WINNER_ID).awardedXp()).isEqualTo(107);
        assertThat(results.get(LOSER_ID).awardedXp()).isEqualTo(42);
        assertThat(winner.getExperienceTotal()).isEqualTo(107);
        assertThat(loser.getExperienceTotal()).isEqualTo(42);
        assertThat(winner.getWins()).isEqualTo(1);
        assertThat(winner.getLosses()).isZero();
        assertThat(loser.getWins()).isZero();
        assertThat(loser.getLosses()).isEqualTo(1);
        assertThat(winnerRating.getWins()).isEqualTo(1);
        assertThat(winnerRating.getLosses()).isZero();
        assertThat(loserRating.getWins()).isZero();
        assertThat(loserRating.getLosses()).isEqualTo(1);
        verify(skillRatingRepository, times(2)).save(any());
        verify(experienceRepository, times(2)).save(any());
        verify(jdbcTemplate).execute("REFRESH MATERIALIZED VIEW CONCURRENTLY leaderboard");
    }

    @Test
    void rankedConcedeCountsConcedingPlayerAsLoss() {
        Game game = activeGame("QUEUE");
        User concedingPlayer = user(WINNER_ID);
        User opponent = user(LOSER_ID);
        SkillRating concedingRating = rating(WINNER_ID, 1000);
        SkillRating opponentRating = rating(LOSER_ID, 1000);
        when(gameRepository.findByIdForUpdate(GAME_ID)).thenReturn(Optional.of(game));
        when(userRepository.findByIdForUpdate(LOSER_ID)).thenReturn(Optional.of(opponent));
        when(userRepository.findByIdForUpdate(WINNER_ID)).thenReturn(Optional.of(concedingPlayer));
        when(skillRatingRepository.findByUserId(LOSER_ID)).thenReturn(Optional.of(opponentRating));
        when(skillRatingRepository.findByUserId(WINNER_ID)).thenReturn(Optional.of(concedingRating));

        Map<Long, PlayerMatchResult> results = adapter.closeMatch(
            GAME_ID, LOSER_ID, WINNER_ID, "QUEUE", false, "CONCEDED", Map.of());

        assertThat(results.get(LOSER_ID).result()).isEqualTo("WIN");
        assertThat(results.get(WINNER_ID).result()).isEqualTo("LOSS");
        assertThat(opponent.getWins()).isEqualTo(1);
        assertThat(opponent.getLosses()).isZero();
        assertThat(concedingPlayer.getWins()).isZero();
        assertThat(concedingPlayer.getLosses()).isEqualTo(1);
        assertThat(opponentRating.getWins()).isEqualTo(1);
        assertThat(opponentRating.getLosses()).isZero();
        assertThat(concedingRating.getWins()).isZero();
        assertThat(concedingRating.getLosses()).isEqualTo(1);
    }

    @Test
    void missingRankedRowsStartAtOneThousand() {
        Game game = activeGame("QUEUE");
        when(gameRepository.findByIdForUpdate(GAME_ID)).thenReturn(Optional.of(game));
        when(userRepository.findByIdForUpdate(WINNER_ID)).thenReturn(Optional.of(user(WINNER_ID)));
        when(userRepository.findByIdForUpdate(LOSER_ID)).thenReturn(Optional.of(user(LOSER_ID)));
        when(skillRatingRepository.findByUserId(any())).thenReturn(Optional.empty());

        Map<Long, PlayerMatchResult> results = adapter.closeMatch(
            GAME_ID, WINNER_ID, LOSER_ID, "QUEUE", false, "PRIZES", Map.of());

        assertThat(results.get(WINNER_ID).ratingBefore()).isEqualTo(1000);
        assertThat(results.get(WINNER_ID).ratingAfter()).isEqualTo(1016);
        assertThat(results.get(LOSER_ID).ratingAfter()).isEqualTo(984);
    }

    @Test
    void loserAbandonmentGetsNoBaseXpAndDailyCapTruncatesKoXp() {
        Game game = activeGame("ROOM");
        when(gameRepository.findByIdForUpdate(GAME_ID)).thenReturn(Optional.of(game));
        when(userRepository.findByIdForUpdate(WINNER_ID)).thenReturn(Optional.of(user(WINNER_ID)));
        when(userRepository.findByIdForUpdate(LOSER_ID)).thenReturn(Optional.of(user(LOSER_ID)));
        when(skillRatingRepository.findByUserId(any())).thenReturn(Optional.empty());
        when(experienceRepository.sumAppliedXpForDay(eq(WINNER_ID), any(), any())).thenReturn(995L);

        Map<Long, PlayerMatchResult> results = adapter.closeMatch(
            GAME_ID, WINNER_ID, LOSER_ID, "ROOM", false, "CONCEDED", Map.of(WINNER_ID, 7, LOSER_ID, 4));

        assertThat(results.get(WINNER_ID).requestedXp()).isEqualTo(57);
        assertThat(results.get(WINNER_ID).awardedXp()).isEqualTo(5);
        assertThat(results.get(WINNER_ID).dailyXp()).isEqualTo(1000);
        assertThat(results.get(LOSER_ID).baseXp()).isZero();
        assertThat(results.get(LOSER_ID).awardedXp()).isEqualTo(4);
    }

    @Test
    void finishedGameReturnsStoredTransactionsWithoutApplyingAgain() {
        Game game = activeGame("QUEUE");
        game.setStatus("FINISHED");
        ExperienceTransaction stored = ExperienceTransaction.builder()
            .userId(WINNER_ID)
            .gameId(GAME_ID)
            .matchType("QUEUE")
            .result("WIN")
            .baseXp(100)
            .koXp(2)
            .requestedXp(102)
            .appliedXp(102)
            .experienceBefore(0)
            .experienceAfter(102)
            .levelBefore(1)
            .levelAfter(1)
            .dailyEarnedAfter(102)
            .ratingBefore(1000)
            .ratingAfter(1016)
            .leagueBefore("BRONZE")
            .leagueAfter("BRONZE")
            .build();
        when(gameRepository.findByIdForUpdate(GAME_ID)).thenReturn(Optional.of(game));
        when(experienceRepository.findByUserIdAndGameId(WINNER_ID, GAME_ID)).thenReturn(Optional.of(stored));

        Map<Long, PlayerMatchResult> results = adapter.closeMatch(
            GAME_ID, WINNER_ID, LOSER_ID, "QUEUE", false, "PRIZES", Map.of());

        assertThat(results.get(WINNER_ID).awardedXp()).isEqualTo(102);
        verify(userRepository, never()).save(any());
        verify(experienceRepository, never()).save(any());
    }

    @Test
    void rankedMatchRefreshesLeaderboardOnlyAfterCommit() {
        stubRankedMatch();
        TransactionSynchronizationManager.initSynchronization();
        try {
            closeRankedMatch();

            verify(jdbcTemplate, never()).execute(REFRESH_SQL);
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
            verify(jdbcTemplate).execute(REFRESH_SQL);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void leaderboardRefreshFailureAfterCommitIsSwallowed() {
        stubRankedMatch();
        doThrow(new DataAccessResourceFailureException("boom")).when(jdbcTemplate).execute(REFRESH_SQL);
        TransactionSynchronizationManager.initSynchronization();
        try {
            closeRankedMatch();

            assertThatCode(() -> TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit))
                .doesNotThrowAnyException();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void leaderboardRefreshFailureWithoutSynchronizationDoesNotBreakClosure() {
        stubRankedMatch();
        doThrow(new DataAccessResourceFailureException("boom")).when(jdbcTemplate).execute(REFRESH_SQL);

        assertThatCode(this::closeRankedMatch).doesNotThrowAnyException();
        verify(jdbcTemplate).execute(REFRESH_SQL);
    }

    private void stubRankedMatch() {
        when(gameRepository.findByIdForUpdate(GAME_ID)).thenReturn(Optional.of(activeGame("QUEUE")));
        when(userRepository.findByIdForUpdate(WINNER_ID)).thenReturn(Optional.of(user(WINNER_ID)));
        when(userRepository.findByIdForUpdate(LOSER_ID)).thenReturn(Optional.of(user(LOSER_ID)));
        when(skillRatingRepository.findByUserId(any())).thenReturn(Optional.empty());
    }

    private void closeRankedMatch() {
        adapter.closeMatch(GAME_ID, WINNER_ID, LOSER_ID, "QUEUE", false, "PRIZES", Map.of());
    }

    private Game activeGame(String matchType) {
        return Game.builder()
            .id(GAME_ID)
            .matchType(matchType)
            .player1Id(WINNER_ID)
            .player1DeckId(11L)
            .player2Id(LOSER_ID)
            .player2DeckId(12L)
            .status("ACTIVE")
            .build();
    }

    private User user(Long id) {
        return User.builder().id(id).username("user-" + id).email("u" + id + "@test.com").build();
    }

    private SkillRating rating(Long userId, int value) {
        return SkillRating.builder()
            .userId(userId)
            .currentRating(value)
            .peakRating(value)
            .wins(0)
            .losses(0)
            .totalGames(0)
            .build();
    }
}
