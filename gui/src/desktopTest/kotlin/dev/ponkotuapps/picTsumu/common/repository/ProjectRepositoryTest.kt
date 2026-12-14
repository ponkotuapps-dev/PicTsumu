package dev.ponkotuapps.picTsumu.common.repository

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Path

internal class ProjectRepositoryTest : FreeSpec({
    "共通文書の往復と不正なUTF-8、バージョンの拒否" {
        val table = ProjectTable(2, 1, 1, listOf(ProjectTable.Cell(0, 0, "/images/sample.png")), emptyList())
        val bytes = ProjectDocument.encode(table)
        ProjectDocument.decode(ByteArrayInputStream(bytes)) shouldBe table
        shouldThrow<IOException> { ProjectDocument.decode(ByteArrayInputStream(byteArrayOf(0xc3.toByte()))) }
        val invalid = bytes.toString(Charsets.UTF_8).replace("\"version\":1", "\"version\":2")
        shouldThrow<IOException> { ProjectDocument.decode(ByteArrayInputStream(invalid.toByteArray())) }
    }

    "1 MiBを超える正当な表を保存して読み込める" {
        val count = 1100
        val table = ProjectTable(
            0,
            1,
            count,
            List(count) { ProjectTable.Cell(0, it, "/images/" + "a".repeat(1000) + it) },
            emptyList(),
        )
        val bytes = ProjectDocument.encode(table)
        (bytes.size > 1024 * 1024) shouldBe true
        ProjectDocument.decode(ByteArrayInputStream(bytes)) shouldBe table
    }

    "保存名の更新は表の最新の参照と品質を維持する" {
        val repository = TestProjectRepository()
        val table = ProjectTable(
            2,
            1,
            1,
            listOf(ProjectTable.Cell(0, 0, "/images/sample.png")),
            emptyList(),
            ProjectTable.OutputSettings(jpegQuality = 91),
        )
        repository.save(table)
        val updated = repository.updateOutputName("updated")
        updated.revision shouldBe 3L
        updated.cells shouldBe table.cells
        updated.output shouldBe table.output.copy(nameTemplate = "updated")
        repository.load() shouldBe updated
        repository.updateOutputName("updated") shouldBe updated
    }

    "回収判定は保存済み参照とサムネイルを維持し不明な名前を除外する" {
        val path = Path.of("/images/20261206-010203-1")
        val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, path.toString())), emptyList())
        val recovery = InterruptedImportRecovery(table)
        recovery.shouldRemove(path) shouldBe false
        recovery.shouldRemove(Path.of("$path.thum")) shouldBe false
        recovery.shouldRemove(path.resolveSibling("20261206-010203-2")) shouldBe true
        recovery.shouldRemove(path.resolveSibling("other.png")) shouldBe false
        recovery.shouldRemove(path.resolveSibling(".import-123.tmp")) shouldBe true
        InterruptedImportRecovery(null).shouldRemove(path) shouldBe false
    }

    "上限に達したコピーを確定し上限超過は拒否する" {
        val data = byteArrayOf(1, 2, 3)
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        copyManagedImage(ByteArrayInputStream(data), output, 3, {}, { progress.add(it) }) shouldBe 3L
        output.toByteArray().toList() shouldBe data.toList()
        progress shouldBe listOf(3L)
        shouldThrow<IOException> {
            copyManagedImage(ByteArrayInputStream(data), ByteArrayOutputStream(), 2, {}, {})
        }
    }
})

private class TestProjectRepository : JvmProjectRepository(AppPref(PrefStoreMock())) {
    private var stored: ProjectTable? = null

    override fun loadCommitted() = stored

    override fun saveCommitted(table: ProjectTable) {
        stored = table.detached()
    }

    override fun cleanupUnreferenced(before: ProjectTable, updated: ProjectTable) = Unit

    override fun stageArchiveImage(
        source: Path,
        excludedNames: Set<String>,
        onReserved: (String) -> Unit,
    ): ProjectTable.Cell = error("No archive in this test")

    override fun discardArchiveImage(path: String, failure: Throwable) = Unit
}
