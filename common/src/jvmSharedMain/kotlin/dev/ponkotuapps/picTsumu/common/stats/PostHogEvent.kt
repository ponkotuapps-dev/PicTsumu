package dev.ponkotuapps.picTsumu.common.stats

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.time.Instant

@Serializable
data class PostHogEvent(
    // The event name, up to 200 bytes. See limits.
    val event: String,
    // A unique ID for this event. Use a UUIDv7. See event UUIDs.
    val uuid: String,
    // Who did it, up to 200 bytes. See choosing a distinct ID.
    @SerialName("distinct_id")
    val distinctId: String,
    // When the event happened,
    // in RFC 3339 format with at least millisecond precision,
    // like 2026-10-19T12:00:00.000Z.
    // You can send more precise values.
    val timestamp: String = Instant.now().toString(),
    // The session ID, as a string. Same as the $session_id property.
    @SerialName("session_id")
    val sessionId: String? = null,
    // The window ID, as a string. Same as the $window_id property.
    @SerialName("window_id")
    val windowId: String? = null,
    // Settings for how PostHog processes this event. See event options.
    val options: JsonObject? = null,
    // The event's properties. Must be a JSON object.
    val properties: JsonObject? = null,
)
