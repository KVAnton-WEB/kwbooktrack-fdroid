package ru.antonkw.kwbooktrack.ui.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.antonkw.kwbooktrack.data.db.entity.MediaType

class RoutesTest {

    @Test
    fun `note editor carries its kind in the route`() {
        // Тип заметки едет в маршруте: без него шаблон `?kind={kind}` с
        // defaultValue матчился бы и на маршрут без query, и FAB «добавить
        // заметку» открывал бы редактор рецензии.
        assertThat(Routes.noteEditor(42, MediaType.BOOKS))
            .isEqualTo("notes/new/42/BOOKS?kind=NOTE")
        assertThat(Routes.noteEditorReview(42, MediaType.BOOKS))
            .isEqualTo("notes/new/42/BOOKS?kind=REVIEW")
        // Владелец заметки — книга или фильм, поэтому в маршруте едут оба.
        assertThat(Routes.noteEditor(7, MediaType.MOVIES))
            .isEqualTo("notes/new/7/MOVIES?kind=NOTE")
    }

    @Test
    fun `series routes carry the kind filled in`() {
        // Маршрут сериала объявлен с `?kind={kind}`, но переходить надо по
        // готовой строке: незаполненный плейсхолдер ушёл бы в маршрут как
        // текст, и редактор сохранил бы фильм вместо сериала.
        assertThat(Routes.addSeries()).isEqualTo("series/new?kind=SERIES")
        assertThat(Routes.editSeries(7)).isEqualTo("series/7/edit?kind=SERIES")
        assertThat(Routes.seriesDetail(7)).isEqualTo("series/7")
    }

    @Test
    fun `detail route depends on the media type`() {
        // Сериал — не книга и не фильм: его карточка — своя. Раньше «всё
        // остальное — книга» отправляло сериал в карточку книги с тем же id.
        assertThat(Routes.detailFor(MediaType.BOOKS, 7)).isEqualTo("books/7")
        assertThat(Routes.detailFor(MediaType.MOVIES, 7)).isEqualTo("movies/7")
        assertThat(Routes.detailFor(MediaType.SERIALS, 7)).isEqualTo("series/7")
    }
}
