package com.example.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * In-memory reactive domain invalidation bus replacing Firestore snapshot listeners cleanly:
 * any write emits an invalidation topic, immediately triggering active UI collectors to refresh
 * from REST API v1, plus optional gentle polling while subscribed.
 */
object RealtimeSyncBus {
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val events: Flow<String> = _events.asSharedFlow()

    fun notifyChanged(topic: String) {
        _events.tryEmit(topic.trim().lowercase())
    }

    fun <T> observeTopic(
        vararg topics: String,
        pollIntervalMs: Long = 30_000L,
        fetcher: suspend () -> T
    ): Flow<T> = channelFlow {
        val topicSet = topics.map { it.trim().lowercase() }.toSet()
        send(fetcher())

        val pollJob = launch {
            if (pollIntervalMs > 0L) {
                while (true) {
                    delay(pollIntervalMs)
                    send(fetcher())
                }
            }
        }

        try {
            events.collectLatest { changed ->
                if (changed == "*" || changed in topicSet) {
                    send(fetcher())
                }
            }
        } finally {
            pollJob.cancel()
        }
    }
}
