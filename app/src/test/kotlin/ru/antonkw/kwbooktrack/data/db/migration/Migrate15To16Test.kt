package ru.antonkw.kwbooktrack.data.db.migration

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase

/**
 * Migration v15 → v16: уникальность номеров сезонов и эпизодов и индекс по
 * виду строки фильма.
 *
 * Дубли, успевшие появиться в базе, удаляются: иначе уникальный индекс не
 * создать, и база не открылась бы.
 */
@RunWith(RobolectricTestRunner::class)
class Migrate15To16Test {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test-migration-15-to-16.db"

    @Before
    fun setUp() {
        ctx.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun migrationCreatesUniqueIndicesAndRemovesDuplicates() = runBlocking {
        createV15Database()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(15) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
        helper.writableDatabase.use { db ->
            Migrate15To16.migrate(db)

            db.query("PRAGMA index_list('series_seasons')").use { cursor ->
                val indexes = mutableListOf<String>()
                while (cursor.moveToNext()) indexes += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertThat(indexes).contains("index_series_seasons_series_id_number")
            }
            // Дубль сезона с тем же номером удалён — осталась одна строка.
            db.query("SELECT COUNT(*) FROM series_seasons").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getInt(0)).isEqualTo(1)
            }
            // Индекс по виду строки фильма создан.
            db.query("PRAGMA index_list('movies')").use { cursor ->
                val indexes = mutableListOf<String>()
                while (cursor.moveToNext()) indexes += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertThat(indexes).contains("index_movies_kind")
            }
        }
        helper.close()
    }

    @Test
    fun roomOpensMigratedDatabaseAndKeepsRows() = runBlocking {
        createV15Database()

        val db = Room.databaseBuilder(ctx, KwBooktrackDatabase::class.java, dbName)
            .addMigrations(Migrate15To16, Migrate16To17)
            .build()
        try {
            // Первый запрос открывает базу: Room проверяет схему и, если не
            // сошлась с описанием сущностей, падает здесь.
            assertThat(db.movieDao().getAll().single().title).isEqualTo("Норвежский лес")
            assertThat(db.seriesDao().observeSeasons(1L).first()).hasSize(1)
        } finally {
            db.close()
        }
    }

    /** База версии 15: схема v9 плюс миграции 9 → 10 … 14 → 15. */
    private fun createV15Database() {
        val helper: SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(9) {
                        override fun onConfigure(db: SupportSQLiteDatabase) {
                            db.execSQL("PRAGMA foreign_keys = ON")
                        }

                        override fun onCreate(db: SupportSQLiteDatabase) {
                            for (stmt in TestSchemas.v9) db.execSQL(stmt)
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                            // Тест открывает v9 напрямую.
                        }
                    },
                )
                .build(),
        )
        helper.writableDatabase.use { db ->
            Migrate9To10.migrate(db)
            Migrate10To11.migrate(db)
            Migrate11To12.migrate(db)
            Migrate12To13.migrate(db)
            Migrate13To14.migrate(db)
            Migrate14To15.migrate(db)
            db.execSQL(
                "INSERT INTO movies (id, title, is_downloaded, created_at, updated_at, source, " +
                    "title_search, people_search, extra_fields, kind) " +
                    "VALUES (1, 'Норвежский лес', 0, 0, 0, 'MANUAL', '', '', '{}', 'MOVIE')",
            )
            // Сезон и эпизод — плюс дубль сезона с тем же номером: без
            // чистки уникальный индекс не создать.
            db.execSQL("INSERT INTO series_seasons (id, series_id, number, episodes_count) VALUES (1, 1, 1, 1)")
            db.execSQL("INSERT INTO series_seasons (id, series_id, number, episodes_count) VALUES (2, 1, 1, 1)")
            db.execSQL("INSERT INTO series_episodes (id, season_id, series_id, number) VALUES (1, 1, 1, 1)")
            db.version = 15
        }
        helper.close()
    }
}
