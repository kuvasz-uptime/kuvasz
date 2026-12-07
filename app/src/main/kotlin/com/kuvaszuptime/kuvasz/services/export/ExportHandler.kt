package com.kuvaszuptime.kuvasz.services.export

import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import jakarta.inject.Singleton
import tools.jackson.dataformat.yaml.YAMLMapper
import java.io.InputStream
import java.io.Writer
import java.nio.file.StandardOpenOption
import java.time.Instant
import kotlin.io.path.bufferedWriter
import kotlin.io.path.createTempFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.inputStream

@Singleton
class ExportHandler(private val yamlMapper: YAMLMapper) {

    /**
     * Returns the given content map as a YAML download.
     */
    fun <E : Any> createYamlDownloadFrom(fileNamePrefix: String, content: Map<String, E>): HttpResponse<InputStream> =
        downloadOf(fileNamePrefix, YAML_EXTENSION, MediaType.APPLICATION_YAML) { writer ->
            yamlMapper.writeValue(writer, content)
        }

    /**
     * Returns the CSV content that [writeContent] writes as a download.
     */
    fun createCsvDownloadFrom(fileNamePrefix: String, writeContent: (Appendable) -> Unit): HttpResponse<InputStream> =
        downloadOf(fileNamePrefix, CSV_EXTENSION, TEXT_CSV_UTF8) { writer ->
            writer.append(UTF8_BOM)
            writeContent(writer)
        }

    /**
     * It's not a file response on purpose, because Micronaut lets the browsers cache those for a minute, but an export
     * always has to be up-to-date.
     */
    private fun downloadOf(
        fileNamePrefix: String,
        extension: String,
        contentType: String,
        writeContent: (Writer) -> Unit,
    ): HttpResponse<InputStream> =
        HttpResponse.ok(temporaryFileOf(writeContent))
            .contentType(contentType)
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"$fileNamePrefix${Instant.now().epochSecond}$extension\"",
            )
            .header(HttpHeaders.CACHE_CONTROL, "no-store")

    /**
     * An export can be large, so it's written to a temporary file, instead of keeping it in the memory. The file is
     * deleted when the returned stream is closed, or right away if it can't be written.
     */
    private fun temporaryFileOf(writeContent: (Writer) -> Unit): InputStream {
        val file = createTempFile(TEMP_FILE_PREFIX)

        return runCatching {
            file.bufferedWriter().use(writeContent)
            file.inputStream(StandardOpenOption.DELETE_ON_CLOSE)
        }.onFailure { file.deleteIfExists() }.getOrThrow()
    }

    companion object {
        const val TEXT_CSV_UTF8 = "text/csv; charset=utf-8"

        private const val TEMP_FILE_PREFIX = "kuvasz-export"
        private const val YAML_EXTENSION = ".yml"
        private const val CSV_EXTENSION = ".csv"

        // Tells that the file is UTF-8, otherwise it shows the accented letters garbled
        private const val UTF8_BOM = "\uFEFF"
    }
}
