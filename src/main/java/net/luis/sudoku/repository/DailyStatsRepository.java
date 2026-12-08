package net.luis.sudoku.repository;

import net.luis.sudoku.domain.StatsEntry;
import net.luis.utils.io.database.Sql;
import net.luis.utils.io.database.exception.SqlException;
import net.luis.utils.io.database.query.SqlAlias;
import net.luis.utils.io.database.query.util.SqlSetClause;
import net.luis.utils.io.database.query.util.SqlSetType;
import net.luis.utils.io.database.table.SqlColumn;
import net.luis.utils.io.database.transaction.SqlTransaction;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.UUID;

import static net.luis.sudoku.db.schema.Schema.*;

/**
 * Reads and writes {@code daily_stats}, the daily puzzle's own aggregate (see {@link net.luis.sudoku.db.schema.Schema#DAILY_STATS}).
 * <p>
 * The same shape and the same merge rules as {@link StatsRepository}: every counter accumulates, the best
 * time keeps the smaller of the two, and only a solve contributes a time.
 */
public final class DailyStatsRepository {
	
	private static final List<SqlSetClause<StatsEntry, ?>> MERGE_CLAUSES = List.of(
		new SqlSetClause<>(DAILY_STATS_GAMES_PLAYED, DAILY_STATS_GAMES_PLAYED.of(SqlAlias.EXCLUDED), SqlSetType.INCREMENT),
		new SqlSetClause<>(DAILY_STATS_SOLVED, DAILY_STATS_SOLVED.of(SqlAlias.EXCLUDED), SqlSetType.INCREMENT),
		new SqlSetClause<>(DAILY_STATS_FAILED, DAILY_STATS_FAILED.of(SqlAlias.EXCLUDED), SqlSetType.INCREMENT),
		new SqlSetClause<>(DAILY_STATS_BEST_TIME_MS, Sql.least(DAILY_STATS_BEST_TIME_MS, DAILY_STATS_BEST_TIME_MS.of(SqlAlias.EXCLUDED)), SqlSetType.EXPRESSION),
		new SqlSetClause<>(DAILY_STATS_TOTAL_TIME_MS, DAILY_STATS_TOTAL_TIME_MS.of(SqlAlias.EXCLUDED), SqlSetType.INCREMENT),
		new SqlSetClause<>(DAILY_STATS_HINTS_USED, DAILY_STATS_HINTS_USED.of(SqlAlias.EXCLUDED), SqlSetType.INCREMENT)
	);
	
	private static final List<SqlColumn<StatsEntry, ?>> KEY_COLUMNS = List.of(DAILY_STATS_USER_ID, DAILY_STATS_SIZE, DAILY_STATS_VARIANT, DAILY_STATS_DIFFICULTY);
	
	/**
	 * Folds one daily attempt into the aggregate.
	 */
	public void record(@NonNull SqlTransaction transaction, @NonNull UUID userId, int size, @NonNull String variant, int difficulty, boolean solved, long elapsedMs, int hintsUsed) throws SqlException {
		StatsEntry entry = new StatsEntry(
			userId, size, variant, difficulty, 1, solved ? 1 : 0, solved ? 0 : 1, solved ? elapsedMs : null, solved ? elapsedMs : 0L, hintsUsed
		);
		Upserts.upsert(transaction, DAILY_STATS, entry, KEY_COLUMNS, MERGE_CLAUSES);
	}
	
	public @NonNull List<StatsEntry> findByUser(@NonNull SqlTransaction transaction, @NonNull UUID userId) throws SqlException {
		return transaction.from(DAILY_STATS).select().where(Sql.equalTo(DAILY_STATS_USER_ID, userId))
			.orderBy(DAILY_STATS_SIZE.ascending(), DAILY_STATS_VARIANT.ascending(), DAILY_STATS_DIFFICULTY.ascending())
			.fetch();
	}
}
