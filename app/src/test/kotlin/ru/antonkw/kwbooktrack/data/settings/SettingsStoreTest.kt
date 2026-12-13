package ru.antonkw.kwbooktrack.data.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.antonkw.kwbooktrack.data.db.entity.MediaType
import ru.antonkw.kwbooktrack.data.media.LibrarySort

/** Настройки темы и языка: сохраняются и применяются к ресурсам. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class SettingsStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kwbooktrack_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun defaultIsFollowSystem() {
        assertThat(SettingsStore.themeMode(context)).isEqualTo(ThemeMode.SYSTEM)
        assertThat(SettingsStore.language(context)).isEqualTo(AppLanguage.SYSTEM)
        assertThat(SettingsStore.languageTag(context)).isNull()
    }

    @Test
    fun themeAndLanguageArePersisted() {
        val store = SettingsStore(context)
        store.setThemeMode(ThemeMode.LIGHT)
        store.setLanguage(AppLanguage.ENGLISH)

        assertThat(SettingsStore.themeMode(context)).isEqualTo(ThemeMode.LIGHT)
        assertThat(SettingsStore.language(context)).isEqualTo(AppLanguage.ENGLISH)
        assertThat(SettingsStore.languageTag(context)).isEqualTo("en")
    }

    @Test
    fun gridLayoutIsKeptPerMediaType() {
        val store = SettingsStore(context)
        store.setGridLayout(MediaType.BOOKS, true)

        assertThat(store.gridLayout(MediaType.BOOKS)).isTrue()
        assertThat(store.gridLayout(MediaType.MOVIES)).isFalse()
        assertThat(store.gridLayout(MediaType.SERIALS)).isFalse()
    }

    @Test
    fun sortIsKeptPerMediaType() {
        val store = SettingsStore(context)
        store.setSort(MediaType.BOOKS, LibrarySort.TITLE)

        assertThat(store.sort(MediaType.BOOKS)).isEqualTo(LibrarySort.TITLE)
        assertThat(store.sort(MediaType.MOVIES)).isEqualTo(LibrarySort.RECENT)
        // У сериалов по умолчанию порядок по дате просмотра.
        assertThat(store.sort(MediaType.SERIALS)).isEqualTo(LibrarySort.DATE)
    }

    @Test
    fun sortDirectionIsKeptPerSort() {
        val store = SettingsStore(context)
        // По алфавиту — вперёд, по дате — назад.
        assertThat(store.sortDescending(MediaType.BOOKS, LibrarySort.TITLE)).isFalse()
        assertThat(store.sortDescending(MediaType.BOOKS, LibrarySort.DATE)).isTrue()

        store.setSortDescending(MediaType.BOOKS, LibrarySort.TITLE, true)
        assertThat(store.sortDescending(MediaType.BOOKS, LibrarySort.TITLE)).isTrue()
        assertThat(store.sortDescending(MediaType.BOOKS, LibrarySort.DATE)).isTrue()
    }

    @Test
    fun wrappedContextReadsChosenLanguage() {
        // Система — русская: без переопределения ресурсы русские.
        assertThat(context.getString(ru.antonkw.kwbooktrack.R.string.settings_theme_light))
            .isEqualTo("Светлая")

        val wrapped = LocaleContextWrapper.wrap(context, "en")
        assertThat(wrapped.resources.configuration.locales[0].language).isEqualTo("en")
        assertThat(wrapped.getString(ru.antonkw.kwbooktrack.R.string.settings_theme_light))
            .isEqualTo("Light")
    }
}
