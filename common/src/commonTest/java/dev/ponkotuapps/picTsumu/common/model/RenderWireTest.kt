@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class RenderWireTest : FreeSpec({
    "PNG default and legacy unspecified compression both serialize as level 6" {
        val commands = listOf(DrawCommand.Fill(DrawBounds(0f, 0f, 1f, 1f), 0xff000000u))
        for (request in listOf(
            DrawRequest("/out", "/work", commands),
            DrawRequest("/out", "/work", commands, pngCompressionLevel = null)
        )) {
            val output = Json.parseToJsonElement(request.toJson()).jsonObject.getValue("output").jsonObject
            output.getValue("compressionLevel").jsonPrimitive.content shouldBe "6"
        }
        ProjectTable.OutputSettings().pngCompressionLevel shouldBe 6
    }

    "パス上限は文字数ではなく UTF-8 バイト数で検査する" {
        val bounds = DrawBounds(0f, 0f, 1f, 1f)
        DrawCommand.Image(bounds, "/" + "猫".repeat(1365))
        shouldThrow<IllegalArgumentException> { DrawCommand.Image(bounds, "/" + "猫".repeat(1366)) }
            .message shouldBe "filePath exceeds 4096 UTF-8 bytes"
    }
    "renderer の旧要求サイズ上限を超える JSON を生成する" {
        val path = "/" + "猫".repeat(1300)
        val command = DrawCommand.Image(DrawBounds(0f, 0f, 1f, 1f), path)
        val request = DrawRequest("/out", "/work", List(300) { command })
        (request.toJson().encodeToByteArray().size > 1024 * 1024) shouldBe true
    }
    "エスケープで UTF-8 JSON が旧上限を超えても生成する" {
        val path = "/" + "\\".repeat(3800)
        val command = DrawCommand.Image(DrawBounds(0f, 0f, 1f, 1f), path)
        val request = DrawRequest("/out", "/work", List(150) { command })
        (request.toJson().encodeToByteArray().size > 1024 * 1024) shouldBe true
    }
    "100000件を超える描画命令を生成する" {
        val command = DrawCommand.Fill(DrawBounds(0f, 0f, 1f, 1f), 0xff000000u)
        val request = DrawRequest("/out", "/work", List(100001) { command })
        val decoded = Json.decodeFromString<RenderWireRequest>(request.toJson())
        decoded.drawCommands.size shouldBe 100001
    }
    "描画要求は形式別の値と命令を型付き JSON にする" {
        val bounds = DrawBounds(0.25f, 0.5f, 4.5f, 5.75f)
        val request = DrawRequest(
            "/出力.png",
            "/作業",
            listOf(
                DrawCommand.Fill(bounds, 0x00112233u),
                DrawCommand.Stroke(bounds, 0xff445566u, 1f, 2f, 3f, 4f),
                DrawCommand.Image(bounds, "/画像.png"),
            ),
            ProjectTable.OutputFormat.PNG,
            pngCompressionLevel = 7
        )
        val json = request.toJson()
        val decoded = Json.decodeFromString<RenderWireRequest>(json)
        decoded.version shouldBe 1
        decoded.output shouldBe RenderWireOutput("/出力.png", "png", compressionLevel = 7)
        decoded.workDir shouldBe "/作業"
        decoded.drawCommands.map { it.type } shouldBe listOf("rectFill", "rectStroke", "image")
        decoded.drawCommands[0].color shouldBe "#00112233"
        decoded.drawCommands[1].strokeLeft shouldBe 3f
        decoded.drawCommands[2].filePath shouldBe "/画像.png"
        val output = Json.parseToJsonElement(json).jsonObject.getValue("output").jsonObject
        ("quality" in output) shouldBe false
        val commands = Json.parseToJsonElement(json).jsonObject.getValue("drawCommands").jsonArray
        commands[2].jsonObject.getValue("left").jsonPrimitive.content shouldBe "0.25"
        ("color" in commands[2].jsonObject) shouldBe false
    }
})
