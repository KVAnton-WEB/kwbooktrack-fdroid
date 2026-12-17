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
import ru.antonkw.kwbooktrack.data.db.entity.MediaKind

/**
 * Migration v14 → v15: у фильма появляется «вид» (фильм или сериал), а рядом
 * заводятся таблицы сезонов, эпизодов и отметок просмотра эпизодов.
 *
 * Старые строки `movies` — это фильмы: после миграции у них `kind = 'MOVIE'`,
 * библиотека не теряется.
 */
@RunWith(RobolectricTestRunner::class)
class Migrate14To15Test {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test-migration-14-to-15.db"

    @Before
    fun setUp() {
        ctx.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun migrationAddsKindAndSeriesTables() = runBlocking {
        createV14Database()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(14) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
        helper.writableDatabase.use { db ->
            Migrate14To15.migrate(db)

            db.query("SELECT kind FROM movies WHERE id = 1").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("MOVIE")
            }

            val tables = mutableListOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                while (cursor.moveToNext()) tables += cursor.getString(0)
            }
            assertThat(tables).containsAtLeast("series_seasons", "series_episodes", "series_episode_watches")
        }
        helper.close()
    }

    @Test
    fun roomOpensMigratedDatabaseAndKeepsRows() = runBlocking {
        createV14Database()

        val db = Room.databaseBuilder(ctx, KwBooktrackDatabase::class.java, dbName)
            .addMigrations(Migrate14To15, Migrate15To16, Migrate16To17)
            .build()
        try {
            // Первый запрос открывает базу: Room проверяет схему и, если не
            // сошлась с описанием сущностей, падает здесь.
            assertThat(db.movieDao().getAll().single().kind).isEqualTo(MediaKind.MOVIE)
            assertThat(db.seriesDao().observeSeasons(1L).first()).isEmpty()
        } finally {
            db.close()
        }
    }

    /** База версии 14: схема v9 плюс миграции 9 → 10 … 13 → 14. */
    private fun createV14Database() {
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
            db.execSQL(
                "INSERT INTO movies (id, title, is_downloaded, created_at, updated_at, source, " +
                    "title_search, people_search, extra_fields) " +
                    "VALUES (1, 'Норвежский лес', 0, 0, 0, 'MANUAL', '', '', '{}')",
            )
            db.version = 14
        }
        helper.close()
    }
}
