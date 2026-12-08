package ru.antonkw.kwbooktrack.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration v14 → v15: сериалы.
 *
 * У строки фильма появляется колонка `kind` — фильм это или сериал. Старые
 * строки — фильмы, поэтому `DEFAULT 'MOVIE'`: библиотека не теряется.
 *
 * Сезоны, эпизоды и отметки просмотра — новые таблицы, переносить нечего.
 */
val Migrate14To15: Migration = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN kind TEXT NOT NULL DEFAULT 'MOVIE'")
        db.execSQL(CREATE_SEASONS)
        db.execSQL(CREATE_EPISODES)
        db.execSQL(CREATE_WATCHES)
        db.execSQL("CREATE INDEX `index_series_seasons_series_id` ON `series_seasons` (`series_id`)")
        db.execSQL("CREATE INDEX `index_series_episodes_season_id` ON `series_episodes` (`season_id`)")
        db.execSQL("CREATE INDEX `index_series_episodes_series_id` ON `series_episodes` (`series_id`)")
        db.execSQL("CREATE INDEX `index_series_episode_watches_watched_at` ON `series_episode_watches` (`watched_at`)")
    }
}

private const val CREATE_SEASONS =
    "CREATE TABLE IF NOT EXISTS `series_seasons` (" +
        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`series_id` INTEGER NOT NULL, `number` INTEGER NOT NULL, " +
        "`title` TEXT, `episodes_count` INTEGER NOT NULL, `air_date` INTEGER)"

private const val CREATE_EPISODES =
    "CREATE TABLE IF NOT EXISTS `series_episodes` (" +
        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`season_id` INTEGER NOT NULL, `series_id` INTEGER NOT NULL, " +
        "`number` INTEGER NOT NULL, `title` TEXT, `original_title` TEXT, " +
        "`duration_min` INTEGER, `air_date` INTEGER, `description` TEXT)"

private const val CREATE_WATCHES =
    "CREATE TABLE IF NOT EXISTS `series_episode_watches` (" +
        "`series_id` INTEGER NOT NULL, `season_number` INTEGER NOT NULL, " +
        "`episode_number` INTEGER NOT NULL, `watched_at` INTEGER NOT NULL, " +
        "PRIMARY KEY(`series_id`, `season_number`, `episode_number`))"
