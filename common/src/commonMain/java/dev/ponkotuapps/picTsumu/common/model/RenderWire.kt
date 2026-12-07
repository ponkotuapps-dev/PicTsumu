package dev.ponkotuapps.picTsumu.common.model

import kotlinx.serialization.Serializable

/** Serialized render protocol; optional fields are omitted when not applicable. */
@Serializable
internal data class RenderWireRequest(
    val version: Int,
    val output: RenderWireOutput,
    val workDir: String,
    val drawCommands: List<RenderWireCommand>,
)

@Serializable
internal data class RenderWireOutput(
    val filePath: String,
    val format: String,
    val quality: Int? = null,
    val compressionLevel: Int? = null,
)

@Serializable
internal data class RenderWireCommand(
    val type: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val color: String? = null,
    val strokeTop: Float? = null,
    val strokeBottom: Float? = null,
    val strokeLeft: Float? = null,
    val strokeRight: Float? = null,
    val filePath: String? = null,
    val text: String? = null,
    val alignment: String? = null,
    val fontSize: Float? = null,
    val fontPath: String? = null,
    val clipBounds: DrawBounds? = null,
)
