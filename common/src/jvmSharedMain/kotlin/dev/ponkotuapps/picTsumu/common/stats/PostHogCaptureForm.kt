package dev.ponkotuapps.picTsumu.common.stats

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class PostHogCaptureForm(
    // When you built this batch, in RFC 3339 format.
    // like as "2026-10-19T12:00:00.250Z"
    @SerialName("created_at")
    val createdAt: String = Instant.now().toString(),

    // true to send the batch as a historical migration.
    // It applies to every event in the request,
    // so send historical and live events in separate requests.
    @SerialName("historical_migration")
    val historicalMigration: Boolean? = null,

    // The events. It can't be empty.
    val batch: List<PostHogEvent>,
)
