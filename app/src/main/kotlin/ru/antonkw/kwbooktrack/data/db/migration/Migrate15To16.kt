package ru.antonkw.kwbooktrack.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration v15 → v16: уникальность номеров сезонов и эпизодов.
 *
 * Отметка просмотра опознаётся только парой `(сезон, эпизод)`, поэтому два
 * сезона с одинаковым номером (или два эпизода с одинаковым номером в одном
 * сезоне) делают прогресс неоднозначным: «просмотрено» считалось бы по
 * одной из строк, а карточка показывала бы другую.
 *
 * Прежние индексы заменяются составными: поиск по `series_id` и `season_id`
 * ими же и обслуживается (индекс работает по префиксу).
 *
 * Дубли, успевшие появиться в базе, удаляются: без этого уникальный индекс
 * не создать, и база не открылась бы. Удаляем всё, кроме первой строки
 * группы, — прогресс привязан к номерам, а не к id строки.
 */
val Migrate15To16: Migration = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Сезоны: оставляем первый id в группе (сериал, номер).
        db.execSQL(
            "DELETE FROM `series_seasons` WHERE `id` NOT IN " +
                "(SELECT MIN(`id`) FROM `series_seasons` GROUP BY `series_id`, `number`)",
        )
        // Эпизоды удалённого сезона — сироты, им не на чем висеть.
        db.execSQL(
            "DELETE FROM `series_episodes` WHERE `season_id` NOT IN (SELECT `id` FROM `series_seasons`)",
        )
        // Эпизоды: оставляем первый id в группе (сезон, номер).
        db.execSQL(
            "DELETE FROM `series_episodes` WHERE `id` NOT IN " +
                "(SELECT MIN(`id`) FROM `series_episodes` GROUP BY `season_id`, `number`)",
        )
        db.execSQL("DROP INDEX IF EXISTS `index_series_seasons_series_id`")
        db.execSQL("DROP INDEX IF EXISTS `index_series_episodes_season_id`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_series_seasons_series_id_number` " +
                "ON `series_seasons` (`series_id`, `number`)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_series_episodes_season_id_number` " +
                "ON `series_episodes` (`season_id`, `number`)",
        )
        // Вид строки фильтруется почти в каждом запросе к фильмам: без
        // индекса это полный просмотр таблицы.
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_movies_kind` ON `movies` (`kind`)")
    }
}
