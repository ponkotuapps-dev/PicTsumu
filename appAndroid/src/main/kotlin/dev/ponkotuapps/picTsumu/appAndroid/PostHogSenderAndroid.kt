package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.stats.PostHogSender
import dev.ponkotuapps.picTsumu.common.stats.PostHogSenderJvm
import kotlinx.coroutines.flow.first

/** Suspends the sender loop while no foreground component is active. */
internal class PostHogSenderAndroid(components: ForegroundComponents) : PostHogSender {
    private val sender = PostHogSenderJvm(awaitSend = { components.foreground.first { it } })
    override val notifyChannel = sender.notifyChannel
    override val senderJob = sender.senderJob
}
