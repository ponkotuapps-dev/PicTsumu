package dev.ponkotuapps.picTsumu.cliJvm

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** 外部プロファイラーの引数を構成する。シェルを経由せず描画プロセスだけを計測する。 */
internal data class RendererProfile(val tool: String, val output: Path) {
    companion object {
        /** プロファイル結果による入力・出力の上書きを防止する。 */
        fun fromOptions(
            tool: String?,
            path: String?,
            imageOutput: Path,
            inputDir: Path?,
            inputZip: Path?
        ): RendererProfile? {
            require((tool == null) == (path == null)) { "Specify --profile and --profileOut together" }
            if (tool == null) return null
            require(tool == "callgrind" || tool == "perf") { "Unknown profiler: $tool" }
            val file = Path.of(requireNotNull(path)).toAbsolutePath().normalize()
            val output = requireNotNull(file.parent).toRealPath().resolve(file.fileName)
            require(!Files.exists(output, LinkOption.NOFOLLOW_LINKS)) { "Profile output already exists: $output" }
            require(output != imageOutput.parent.toRealPath().resolve(imageOutput.fileName)) {
                "Profile and image outputs must differ"
            }
            require(
                inputDir == null || !output.startsWith(inputDir)
            ) { "Profile output cannot be inside the input directory" }
            require(
                inputZip == null || output != inputZip.toRealPath()
            ) { "Profile output cannot overwrite the input ZIP" }
            require(tool != "callgrind" || '%' !in output.toString()) { "Callgrind output path cannot contain '%'" }
            return RendererProfile(tool, output)
        }
    }

    /** プロファイラーとそのオプションを元のrenderer引数の先頭に付ける。 */
    fun wrap(args: List<String>): List<String> = when (tool) {
        "callgrind" -> listOf("valgrind", "--tool=callgrind", "--callgrind-out-file=$output") + args
        "perf" -> listOf("perf", "record", "--call-graph", "dwarf", "-o", output.toString(), "--") + args
        else -> error("Unknown profiler: $tool")
    }
}
