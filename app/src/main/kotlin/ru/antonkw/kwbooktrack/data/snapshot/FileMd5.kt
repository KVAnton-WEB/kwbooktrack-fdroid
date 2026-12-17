package ru.antonkw.kwbooktrack.data.snapshot

import java.io.File
import java.security.MessageDigest

/**
 * MD5 файла — потоком, без чтения всего файла в память.
 *
 * Им же названы фото в архиве и узнаётся уже сохранённое фото при импорте,
 * поэтому формат (нижний регистр, 32 hex) менять нельзя.
 *
 * @return null, если файл не читается: вызывающий решает, пропустить фото
 *   или откатиться на id.
 */
internal fun fileMd5(file: File): String? = runCatching {
    val digest = MessageDigest.getInstance("MD5")
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    digest.digest().joinToString("") { "%02x".format(it) }
}.getOrNull()
