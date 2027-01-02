package com.mnaggarse.asfar.feature.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

internal enum class RenderPriority(val rank: Int) {
    VISIBLE_PREVIEW(0),
    VISIBLE_FULL(1),
    ADJACENT_FULL(2),
    PREFETCH_PREVIEW(3),
    PREFETCH_FULL(4),
    METADATA(5),
}

/**
 * Lightweight single-worker priority scheduler that keeps one native `erapdf` subprocess busy
 * in strict user-perceived order: visible preview -> visible full-res -> adjacent pages ->
 * prefetch previews/full-res -> deferred metadata. Deduplicates matching in-flight keys and
 * cancels queued prefetch requests that scroll out of range before execution.
 */
internal class PageRenderScheduler(
    private val scope: CoroutineScope,
    private val maxPrefetchDistance: Int = 8,
) {
    private class ScheduledTask(
        val key: String,
        val pageIndex: Int?,
        var priority: RenderPriority,
        var distance: Int,
        val seq: Long,
        val deferred: CompletableDeferred<Any?>,
        val block: suspend () -> Any?,
        var waiters: Int = 0,
        var fromEnqueue: Boolean = false,
        var started: Boolean = false,
    )

    private val queueMutex = Mutex()
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
    private val queued = ArrayList<ScheduledTask>()
    private val byKey = HashMap<String, ScheduledTask>()
    private var nextSeq = 0L
    @Volatile private var focusPage = 0
    @Volatile private var closed = false

    private val workerJob: Job = scope.launch {
        workerLoop()
    }

    private suspend fun workerLoop() {
        while (!closed) {
            val next = popNextLocked()
            if (next == null) {
                wakeSignal.receiveCatching()
                continue
            }
            if (next.deferred.isCancelled) {
                removeIfStillCurrent(next)
                continue
            }
            try {
                val result = next.block()
                next.deferred.complete(result)
            } catch (e: CancellationException) {
                next.deferred.cancel(e)
            } catch (t: Throwable) {
                next.deferred.completeExceptionally(t)
            } finally {
                removeIfStillCurrent(next)
            }
        }
    }

    private suspend fun popNextLocked(): ScheduledTask? = queueMutex.withLock {
        if (queued.isEmpty()) return null
        var bestIdx = 0
        var best = queued[0]
        for (i in 1 until queued.size) {
            val candidate = queued[i]
            if (isHigherPriority(candidate, best)) {
                bestIdx = i
                best = candidate
            }
        }
        queued.removeAt(bestIdx)
        best.started = true
        best
    }

    private fun isHigherPriority(a: ScheduledTask, b: ScheduledTask): Boolean {
        if (a.priority.rank != b.priority.rank) return a.priority.rank < b.priority.rank
        if (a.distance != b.distance) return a.distance < b.distance
        return a.seq < b.seq
    }

    private suspend fun removeIfStillCurrent(task: ScheduledTask) {
        queueMutex.withLock {
            if (byKey[task.key] === task) {
                byKey.remove(task.key)
            }
        }
    }

    suspend fun updateFocusPage(pageIndex: Int, cancelPrefetchBeyond: Int = maxPrefetchDistance) {
        focusPage = pageIndex
        queueMutex.withLock {
            val it = queued.iterator()
            while (it.hasNext()) {
                val task = it.next()
                val p = task.pageIndex ?: continue
                val dist = abs(p - pageIndex)
                task.distance = dist
                val isPreview = task.key.startsWith("prev:")
                val isPrep = task.key.startsWith("dims:") ||
                    task.key.startsWith("crop:") ||
                    task.key.startsWith("prep:")
                val isAnnot = task.key.startsWith("meta:page_annots:")
                val isPageWork = isPreview || isPrep || isAnnot || task.key.startsWith("full:")
                if (!isPageWork) {
                    val isPrefetch = task.priority == RenderPriority.PREFETCH_PREVIEW ||
                        task.priority == RenderPriority.PREFETCH_FULL
                    if (isPrefetch && dist > cancelPrefetchBeyond && task.waiters <= 0) {
                        it.remove()
                        byKey.remove(task.key)
                        task.deferred.cancel()
                    }
                    continue
                }
                if ((dist > cancelPrefetchBeyond || (isAnnot && dist > 1)) && task.waiters <= 0) {
                    it.remove()
                    byKey.remove(task.key)
                    task.deferred.cancel()
                    continue
                }
                task.priority = when {
                    dist == 0 && (isPreview || isPrep || isAnnot) -> RenderPriority.VISIBLE_PREVIEW
                    dist == 0 -> RenderPriority.VISIBLE_FULL
                    dist == 1 && !task.fromEnqueue -> if (isPreview || isPrep || isAnnot) RenderPriority.VISIBLE_PREVIEW else RenderPriority.ADJACENT_FULL
                    dist == 1 -> RenderPriority.ADJACENT_FULL
                    isPreview -> RenderPriority.PREFETCH_PREVIEW
                    else -> RenderPriority.PREFETCH_FULL
                }
            }
        }
        wakeSignal.trySend(Unit)
    }

    suspend fun cancelQueuedPrefetch(keepWithinDistance: Int = -1) {
        val focus = focusPage
        queueMutex.withLock {
            val it = queued.iterator()
            while (it.hasNext()) {
                val task = it.next()
                if (task.waiters > 0) continue
                val isPageWork = task.key.startsWith("prev:") ||
                    task.key.startsWith("full:") ||
                    task.key.startsWith("dims:") ||
                    task.key.startsWith("crop:") ||
                    task.key.startsWith("prep:") ||
                    task.key.startsWith("meta:page_annots:")
                if (!isPageWork) continue
                val dist = task.pageIndex?.let { abs(it - focus) } ?: Int.MAX_VALUE
                if (dist > keepWithinDistance) {
                    it.remove()
                    byKey.remove(task.key)
                    task.deferred.cancel()
                }
            }
        }
    }

    suspend fun <T> submit(
        key: String,
        pageIndex: Int?,
        priority: RenderPriority,
        block: suspend () -> T,
    ): T {
        val task = queueMutex.withLock {
            if (closed) throw CancellationException("PageRenderScheduler is closed")
            val existing = byKey[key]
            if (existing != null && !existing.deferred.isCancelled) {
                existing.waiters++
                existing.fromEnqueue = false
                if (!existing.started && priority.rank < existing.priority.rank) {
                    existing.priority = priority
                }
                existing
            } else {
                val created = ScheduledTask(
                    key = key,
                    pageIndex = pageIndex,
                    priority = priority,
                    distance = pageIndex?.let { abs(it - focusPage) } ?: 0,
                    seq = nextSeq++,
                    deferred = CompletableDeferred(),
                    block = { block() },
                    waiters = 1,
                    fromEnqueue = false,
                )
                queued.add(created)
                byKey[key] = created
                wakeSignal.trySend(Unit)
                created
            }
        }
        return try {
            @Suppress("UNCHECKED_CAST")
            task.deferred.await() as T
        } finally {
            queueMutex.withLock {
                task.waiters = (task.waiters - 1).coerceAtLeast(0)
                // Drop any queued UI-initiated task once nobody awaits it anymore (prevents dead scroll backlog).
                if (!task.started && !task.fromEnqueue && task.waiters == 0 && queued.remove(task)) {
                    byKey.remove(task.key)
                    task.deferred.cancel()
                }
            }
        }
    }

    suspend fun <T> enqueue(
        key: String,
        pageIndex: Int?,
        priority: RenderPriority,
        block: suspend () -> T,
    ) {
        queueMutex.withLock {
            if (closed) return
            val existing = byKey[key]
            if (existing != null && !existing.deferred.isCancelled) {
                if (!existing.started && priority.rank < existing.priority.rank) {
                    existing.priority = priority
                }
                return
            }
            val created = ScheduledTask(
                key = key,
                pageIndex = pageIndex,
                priority = priority,
                distance = pageIndex?.let { abs(it - focusPage) } ?: 0,
                seq = nextSeq++,
                deferred = CompletableDeferred(),
                block = { block() },
                waiters = 0,
                fromEnqueue = true,
            )
            queued.add(created)
            byKey[key] = created
            wakeSignal.trySend(Unit)
        }
    }

    suspend fun cancelQueuedByPrefix(prefix: String) {
        queueMutex.withLock {
            val it = queued.iterator()
            while (it.hasNext()) {
                val task = it.next()
                if (task.key.startsWith(prefix) && task.waiters <= 0) {
                    it.remove()
                    byKey.remove(task.key)
                    task.deferred.cancel()
                }
            }
        }
    }

    fun close() {
        closed = true
        wakeSignal.close()
        workerJob.cancel()
        queued.forEach { it.deferred.cancel() }
        queued.clear()
        byKey.clear()
    }
}
