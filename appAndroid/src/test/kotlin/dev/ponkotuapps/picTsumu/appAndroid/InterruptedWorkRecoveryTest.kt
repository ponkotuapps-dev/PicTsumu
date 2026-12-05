@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

internal class InterruptedWorkRecoveryTest : FreeSpec({
    "画像領域の不存在とシンボリックリンクを区別する" {
        val root = Files.createTempDirectory("pictsumu-image-root")
        try {
            val images = root.resolve("images")
            imageRecoveryDirectoryExists(images.toFile()) shouldBe false
            Files.createDirectory(images)
            imageRecoveryDirectoryExists(images.toFile()) shouldBe true
            Files.delete(images)
            if (Files.getFileStore(root).supportsFileAttributeView("posix")) {
                val outside = Files.createDirectory(root.resolve("outside"))
                val protected = Files.writeString(outside.resolve("keep"), "original")
                Files.createSymbolicLink(images, outside)
                shouldThrow<java.io.IOException> { imageRecoveryDirectoryExists(images.toFile()) }
                Files.readString(protected) shouldBe "original"
                Files.delete(images)
                Files.createSymbolicLink(images, root.resolve("missing-target"))
                shouldThrow<java.io.IOException> { imageRecoveryDirectoryExists(images.toFile()) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "作業領域の一覧取得ができない場合は警告を返す" {
        val root = Files.createTempDirectory("pictsumu-recovery-unavailable")
        try {
            recoverInterruptedWorkDirectories(root.toFile()) shouldBe emptyList()
            val missing = root.resolve("missing").toFile()
            val warnings = recoverInterruptedWorkDirectories(missing)
            warnings.size shouldBe 1
            warnings.single().first shouldBe missing.path
            warnings.single().second shouldBe "Cannot list work directory"
            val file = Files.writeString(root.resolve("file"), "not a directory").toFile()
            recoverInterruptedWorkDirectories(file).single().first shouldBe file.path
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "既知の作業領域だけを回収しリンク先と対象外のファイルを保持する" {
        val root = Files.createTempDirectory("pictsumu-recovery-links")
        try {
            val external = Files.createDirectory(root.resolve("external"))
            val retained = Files.writeString(external.resolve("keep"), "unchanged")
            val work = Files.createDirectory(root.resolve("save-123"))
            Files.writeString(work.resolve("data"), "temporary")
            val unknown = Files.createDirectory(root.resolve("save-other"))
            Files.writeString(unknown.resolve("keep"), "unknown")
            if (Files.getFileStore(root).supportsFileAttributeView("posix")) {
                Files.createSymbolicLink(work.resolve("outside"), external)
                Files.createSymbolicLink(root.resolve("preview-456"), external)
            }
            recoverInterruptedWorkDirectories(root.toFile()) shouldBe emptyList()
            Files.exists(work) shouldBe false
            Files.readString(retained) shouldBe "unchanged"
            Files.readString(unknown.resolve("keep")) shouldBe "unknown"
            if (Files.getFileStore(root).supportsFileAttributeView("posix")) {
                Files.isSymbolicLink(root.resolve("preview-456")) shouldBe true
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "書込み不可の複数の作業領域を回収できない場合は両方の警告を返す" {
        val root = Files.createTempDirectory("pictsumu-recovery-test")
        val work = listOf(root.resolve("save-101"), root.resolve("preview-202"))
        try {
            work.forEach {
                Files.createDirectory(it)
                Files.writeString(it.resolve("data"), "temporary")
            }
            if (Files.getFileStore(root).supportsFileAttributeView("posix")) {
                work.forEach { Files.setPosixFilePermissions(it, PosixFilePermissions.fromString("r-x------")) }
                if (work.none(Files::isWritable)) {
                    val warnings = recoverInterruptedWorkDirectories(root.toFile())
                    warnings.map { it.first }.toSet() shouldBe work.map { it.toString() }.toSet()
                    warnings.forEach { check(it.second.isNotBlank()) }
                }
            }
        } finally {
            work.filter(Files::exists).forEach { path ->
                if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
                    Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
                }
            }
            root.toFile().deleteRecursively()
        }
    }
})
