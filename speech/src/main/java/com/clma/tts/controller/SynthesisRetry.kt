package com.clma.tts.controller

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import java.util.concurrent.ConcurrentMap

/**
 * Awaits the cached computation for [key], trying at most [maxAttempts] times. Before each new
 * attempt the failed [Deferred] is evicted from [cache], so a retry (or a later replay of the same
 * key) really computes again instead of replaying the cached failure. Cancellation is never
 * retried. When every attempt fails the last error is rethrown.
 */
internal suspend fun <K : Any, V> awaitWithRetry(
    cache: ConcurrentMap<K, Deferred<V>>,
    key: K,
    maxAttempts: Int,
    create: () -> Deferred<V>,
): V {
    var lastError: Throwable? = null
    repeat(maxAttempts) {
        val deferred = cache.computeIfAbsent(key) { create() }
        try {
            return deferred.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
            cache.remove(key, deferred)
        }
    }
    throw lastError ?: IllegalStateException("Synthesis retries exhausted for key $key")
}
