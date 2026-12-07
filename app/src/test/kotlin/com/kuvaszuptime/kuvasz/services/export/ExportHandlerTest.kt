package com.kuvaszuptime.kuvasz.services.export

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import tools.jackson.dataformat.yaml.YAMLMapper
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.listDirectoryEntries

class ExportHandlerTest : BehaviorSpec({

    val exportHandler = ExportHandler(YAMLMapper())

    fun temporaryFiles(): List<Path> = Path(System.getProperty("java.io.tmpdir")).listDirectoryEntries("kuvasz-export*")

    given("the createYamlDownloadFrom() method") {

        `when`("the content is written") {
            val filesBefore = temporaryFiles()
            val content = exportHandler
                .createYamlDownloadFrom("export-", mapOf("name" to "Café ✓"))
                .body().shouldNotBeNull()
                .use { it.readAllBytes().decodeToString() }

            then("it should be downloaded, without leaving its temporary file behind") {
                YAMLMapper().readTree(content)["name"].asString() shouldBe "Café ✓"
                (temporaryFiles() - filesBefore.toSet()).shouldBeEmpty()
            }
        }
    }

    given("the createCsvDownloadFrom() method") {

        `when`("the content is written") {
            val filesBefore = temporaryFiles()
            val content = exportHandler
                .createCsvDownloadFrom("export-") { it.append("name\r\n").append("Café ✓\r\n") }
                .body().shouldNotBeNull()
                .use { it.readAllBytes().decodeToString() }

            then("it should be downloaded, without leaving its temporary file behind") {
                content shouldBe "\uFEFFname\r\nCafé ✓\r\n"
                (temporaryFiles() - filesBefore.toSet()).shouldBeEmpty()
            }
        }

        `when`("the content can't be written") {
            val filesBefore = temporaryFiles()
            val exception = shouldThrow<IOException> {
                exportHandler.createCsvDownloadFrom("export-") { throw IOException("the database is gone") }
            }

            then("it should throw the error, without leaving its temporary file behind") {
                exception.message shouldBe "the database is gone"
                (temporaryFiles() - filesBefore.toSet()).shouldBeEmpty()
            }
        }
    }
})
