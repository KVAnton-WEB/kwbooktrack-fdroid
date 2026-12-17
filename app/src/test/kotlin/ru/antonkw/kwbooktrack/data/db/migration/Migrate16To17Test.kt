package ru.antonkw.kwbooktrack.data.db.migration

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.antonkw.kwbooktrack.data.db.KwBooktrackDatabase

/**
 * Migration v16 → v17: у заметок появляется `body_search` — тело в нижнем
 * регистре для поиска в SQL.
 *
 * Регистр сворачивает Kotlin, а не SQL `lower()`: сборка SQLite на Android
 * без ICU оставляет кириллицу в верхнем регистре, и поиск по русским заметкам
 * перестал бы находить их сразу после обновления.
 */
@RunWith(RobolectricTestRunner::class)
class Migrate16To17Test {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test-migration-16-to-17.db"

    @Before
    fun setUp() {
        ctx.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun migrationBackfillsCyrillicInLowercase() {
        createV16Database()

        val helper = openHelper(version = 16)
        helper.writableDatabase.use { db ->
            Migrate16To17.migrate(db)

            db.query("SELECT body_search FROM notes WHERE id = 10").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getString(0)).isEqualTo("мысль о дюне")
            }
        }
        helper.close()
    }

    @Test
    fun roomOpensMigratedDatabaseAndKeepsSearchBody() = runBlocking {
        createV16Database()

        val db = Room.databaseBuilder(ctx, KwBooktrackDatabase::class.java, dbName)
            .addMigrations(Migrate16To17)
            .build()
        try {
            // Первый запрос открывает базу: Room проверяет схему. Поиск по
            // заметке идёт уже по body_search, а не по телу.
            val note = db.noteDao().getAll().single()
            assertThat(note.bodyMd).isEqualTo("Мысль о Дюне")
            assertThat(note.bodySearch).isEqualTo("мысль о дюне")
        } finally {
            db.close()
        }
    }

    /** База версии 16: схема v9 плюс миграции 9 → 10 … 15 → 16. */
    private fun createV16Database() {
        val helper = openHelper(version = 9)
        helper.writableDatabase.use { db ->
            Migrate9To10.migrate(db)
            Migrate10To11.migrate(db)
            Migrate11To12.migrate(db)
            Migrate12To13.migrate(db)
            Migrate13To14.migrate(db)
            Migrate14To15.migrate(db)
            Migrate15To16.migrate(db)
            db.execSQL(
                "INSERT INTO notes (id, media_id, media_type, body_md, kind, created_at, updated_at) " +
                    "VALUES (10, 1, 'BOOKS', 'Мысль о Дюне', 'NOTE', 0, 0)",
            )
            db.version = 16
        }
        helper.close()
    }

    private fun openHelper(version: Int): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(version) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            for (stmt in TestSchemas.v9) db.execSQL(stmt)
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
}
