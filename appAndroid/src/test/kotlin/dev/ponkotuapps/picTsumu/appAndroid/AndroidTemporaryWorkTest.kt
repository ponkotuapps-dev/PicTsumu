@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.util.runCleanupActions
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.CancellationException

/** 独立した回収と中止の扱いを確認する。 */
internal class AndroidTemporaryWorkTest : FreeSpec({
    "回収の失敗後も他の回収を実行し失敗をまとめる" {
        val visited = mutableListOf<Int>()
        val error = shouldThrow<IOException> {
            runCleanupActions(
                listOf(
                    {
                        visited.add(1)
                        throw IOException("first")
                    },
                    { visited.add(2) },
                    {
                        visited.add(3)
                        throw IOException("last")
                    },
                ),
            )
        }
        visited shouldBe listOf(1, 2, 3)
        error.suppressed.map { it.message } shouldBe listOf("first", "last")
    }
    "中止時は残りの回収を実行しない" {
        var continued = false
        shouldThrow<CancellationException> {
            runCleanupActions(
                listOf(
                    { throw CancellationException("cancelled") },
                    { continued = true },
                ),
            )
        }
        continued shouldBe false
    }
    "削除できない一時ファイルがあっても他を回収し管理画像を保持する" {
        val root = Files.createTempDirectory("pictsumu-cleanup-test").toFile()
        try {
            val images = root.resolve("images").apply { mkdir() }
            val work = root.resolve("thumbnail-work").apply { mkdir() }
            val failed = images.resolve(".import-failed.tmp").apply { writeText("failed") }
            val removed = images.resolve(".import-other.tmp").apply { writeText("temporary") }
            val request = work.resolve("thumbnail-request-123.json").apply { writeText("request") }
            val image = images.resolve("20261118-123456-1").apply { writeText("image") }
            val error = shouldThrow<IOException> {
                clearAndroidImportTemporaryFiles(root) { path ->
                    if (path == failed.toPath()) throw IOException("cannot remove $path")
                    Files.deleteIfExists(path)
                }
            }
            error.message!!.contains(failed.name) shouldBe true
            failed.readText() shouldBe "failed"
            removed.exists() shouldBe false
            request.exists() shouldBe false
            image.readText() shouldBe "image"
        } finally {
            root.deleteRecursively()
        }
    }
    "一時領域へのシンボリックリンクはたどらず存在しない領域は無視する" {
        val root = Files.createTempDirectory("pictsumu-cleanup-links")
        try {
            val project = Files.createDirectory(root.resolve("project"))
            val outside = Files.createDirectory(root.resolve("outside"))
            val protected = Files.writeString(outside.resolve(".import-protected.tmp"), "source")
            Files.createSymbolicLink(project.resolve("images"), outside)
            clearAndroidImportTemporaryFiles(project.toFile())
            Files.readString(protected) shouldBe "source"
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "起動時の要求回収はサムネイル要求だけを削除する" {
        val root = Files.createTempDirectory("pictsumu-thumbnail-requests").toFile()
        try {
            val images = root.resolve("images").apply { mkdir() }
            val work = root.resolve("thumbnail-work").apply { mkdir() }
            val request = work.resolve("thumbnail-request-123.json").apply { writeText("request") }
            val other = work.resolve("thumbnail-request-user.json").apply { writeText("other") }
            val imported = images.resolve(".import-pending.tmp").apply { writeText("pending") }
            clearAndroidThumbnailRequests(root)
            request.exists() shouldBe false
            other.readText() shouldBe "other"
            imported.readText() shouldBe "pending"
        } finally {
            root.deleteRecursively()
        }
    }
    "列挙できない領域があっても別の領域を回収する" {
        if ("posix" in java.nio.file.FileSystems.getDefault().supportedFileAttributeViews()) {
            val root = Files.createTempDirectory("pictsumu-cleanup-list")
            val images = Files.createDirectory(root.resolve("images"))
            try {
                val blocked = Files.writeString(images.resolve(".import-protected.tmp"), "source")
                val work = Files.createDirectory(root.resolve("thumbnail-work"))
                val request = Files.writeString(work.resolve("thumbnail-request-123.json"), "request")
                Files.setPosixFilePermissions(images, emptySet())
                if (!Files.isReadable(images)) {
                    val error = shouldThrow<IOException> { clearAndroidImportTemporaryFiles(root.toFile()) }
                    error.message!!.contains("images") shouldBe true
                    Files.exists(request) shouldBe false
                }
                Files.setPosixFilePermissions(images, PosixFilePermission.entries.toSet())
                Files.readString(blocked) shouldBe "source"
            } finally {
                Files.setPosixFilePermissions(images, PosixFilePermission.entries.toSet())
                root.toFile().deleteRecursively()
            }
        }
    }
})
