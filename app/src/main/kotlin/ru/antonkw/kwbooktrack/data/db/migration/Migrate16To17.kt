package ru.antonkw.kwbooktrack.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration v16 → v17: поиск по заметкам уходит в SQL через `body_search`.
 *
 * Раньше заметки читались все и фильтровались в Kotlin: так работал регистр
 * для кириллицы, но на большой библиотеке каждый поиск грузил всю таблицу.
 * Теперь тело хранится в нижнем регистре рядом с исходным и ищется
 * `body_search LIKE '%слово%'`.
 *
 * Backfill идёт через Kotlin `lowercase()`, а не SQL `lower()`: сборка SQLite
 * на Android без ICU сворачивает регистр только для ASCII, и кириллица
 * осталась бы в верхнем регистре — поиск по русским заметкам перестал бы
 * находить их. Так же заполняются `title_search` / `people_search`.
 *
 * ponytail: построчный UPDATE в транзакции миграции. На личной библиотеке
 * (сотни-тысячи заметок) это несколько миллисекунд; один наборный UPDATE
 * потребовал бы сворачивания регистра в SQL — ровно того, что не работает.
 */
val Migrate16To17: Migration = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN body_search TEXT NOT NULL DEFAULT ''")
        db.query("SELECT id, body_md FROM notes").use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val body = cursor.getString(1).lowercase()
                db.execSQL(
                    "UPDATE notes SET body_search = ? WHERE id = ?",
                    arrayOf<Any>(body, id),
                )
            }
        }
    }
}
