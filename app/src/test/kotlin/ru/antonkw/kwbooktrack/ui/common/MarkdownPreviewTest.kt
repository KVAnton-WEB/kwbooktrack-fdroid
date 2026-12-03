package ru.antonkw.kwbooktrack.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownPreviewTest {

    @Test
    fun stripsMarkdownAndCollapsesWhitespace() {
        assertThat(
            markdownPreview("## Заголовок\n\n**жирный** и [ссылка](https://example.com)"),
        ).isEqualTo("Заголовок жирный и ссылка")
    }

    @Test
    fun truncatesLongTextWithEllipsis() {
        val preview = markdownPreview("а".repeat(500), maxChars = 100)
        assertThat(preview).hasLength(101)
        assertThat(preview).endsWith("…")
    }
}
