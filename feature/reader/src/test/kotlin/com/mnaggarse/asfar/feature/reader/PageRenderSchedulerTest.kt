package com.mnaggarse.asfar.feature.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PageRenderSchedulerTest {

    @Test
    fun executesTasksInStrictPriorityOrder() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        val executed = mutableListOf<String>()
        var blockerStarted = false

        // Hold the worker busy so all subsequent tasks queue together.
        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) {
            blockerStarted = true
            gate.await()
        }
        testScheduler.runCurrent()

        scheduler.enqueue("meta", null, RenderPriority.METADATA) { executed += "meta" }
        scheduler.enqueue("prefetch_full", 3, RenderPriority.PREFETCH_FULL) { executed += "prefetch_full" }
        scheduler.enqueue("prefetch_prev", 2, RenderPriority.PREFETCH_PREVIEW) { executed += "prefetch_prev" }
        scheduler.enqueue("adjacent", 1, RenderPriority.ADJACENT_FULL) { executed += "adjacent" }
        scheduler.enqueue("visible_full", 0, RenderPriority.VISIBLE_FULL) { executed += "visible_full" }
        scheduler.enqueue("visible_prev", 0, RenderPriority.VISIBLE_PREVIEW) { executed += "visible_prev" }
        testScheduler.runCurrent()

        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertTrue(blockerStarted)

        assertEquals(
            listOf(
                "visible_prev",
                "visible_full",
                "adjacent",
                "prefetch_prev",
                "prefetch_full",
                "meta",
            ),
            executed,
        )
        scheduler.close()
    }

    @Test
    fun updateFocusPage_dropsDistantQueuedPrefetchTasks() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 3)
        val gate = CompletableDeferred<Unit>()
        val executed = mutableListOf<String>()

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) {
            gate.await()
        }
        runCurrentSafe()

        scheduler.enqueue("p1", 1, RenderPriority.PREFETCH_PREVIEW) { executed += "p1" }
        scheduler.enqueue("p2", 2, RenderPriority.PREFETCH_FULL) { executed += "p2" }
        scheduler.enqueue("p18", 18, RenderPriority.PREFETCH_PREVIEW) { executed += "p18" }
        scheduler.enqueue("p20", 20, RenderPriority.PREFETCH_FULL) { executed += "p20" }
        scheduler.enqueue("meta", null, RenderPriority.METADATA) { executed += "meta" }

        scheduler.updateFocusPage(20)
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("p18", "p20", "meta"), executed)
        scheduler.close()
    }

    @Test
    fun submit_deduplicatesMatchingKeyAndUpgradesPriority() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        val executed = mutableListOf<String>()
        var sharedCalls = 0

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) {
            gate.await()
        }
        runCurrentSafe()

        scheduler.enqueue("page5", 5, RenderPriority.PREFETCH_FULL) {
            sharedCalls++
            executed += "page5"
            "bmp-5"
        }
        scheduler.enqueue("adjacent", 1, RenderPriority.ADJACENT_FULL) {
            executed += "adjacent"
            "adj"
        }
        val upgraded = async {
            scheduler.submit("page5", 5, RenderPriority.VISIBLE_FULL) {
                sharedCalls++
                executed += "page5_should_not_run"
                "wrong"
            }
        }
        runCurrentSafe()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, sharedCalls)
        assertEquals(listOf("page5", "adjacent"), executed)
        assertEquals("bmp-5", upgraded.await())
        scheduler.close()
    }

    @Test
    fun submit_returnsSharedResultForDuplicateWaiters() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        var calls = 0

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) { gate.await() }
        runCurrentSafe()

        val first = async {
            scheduler.submit("k", 2, RenderPriority.PREFETCH_FULL) {
                calls++
                "bmp-2"
            }
        }
        val second = async {
            scheduler.submit("k", 2, RenderPriority.VISIBLE_FULL) {
                calls++
                "bmp-2-dup"
            }
        }
        runCurrentSafe()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, calls)
        assertEquals("bmp-2", first.await())
        assertEquals("bmp-2", second.await())
        scheduler.close()
    }

    @Test
    fun updateFocusPage_rePrioritizesNewFocusPageAheadOfOldPrefetch() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        val executed = mutableListOf<String>()

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) { gate.await() }
        testScheduler.runCurrent()

        scheduler.enqueue("full:p5", 5, RenderPriority.VISIBLE_FULL) { executed += "full:p5" }
        scheduler.enqueue("prev:p10", 10, RenderPriority.PREFETCH_PREVIEW) { executed += "prev:p10" }
        scheduler.enqueue("full:p10", 10, RenderPriority.PREFETCH_FULL) { executed += "full:p10" }

        scheduler.updateFocusPage(10)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("prev:p10", "full:p10", "full:p5"), executed)
        scheduler.close()
    }

    @Test
    fun cancelledSubmit_removesQueuedPrefetchPriorityTask() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        val executed = mutableListOf<String>()

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) { gate.await() }
        testScheduler.runCurrent()

        val staleJob = workerScope.launch {
            scheduler.submit("full:p40", 40, RenderPriority.PREFETCH_FULL) {
                executed += "full:p40"
            }
        }
        scheduler.enqueue("full:p1", 1, RenderPriority.VISIBLE_FULL) {
            executed += "full:p1"
        }
        testScheduler.runCurrent()

        staleJob.cancel()
        testScheduler.runCurrent()
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("full:p1"), executed)
        scheduler.close()
    }

    @Test
    fun close_cancelsQueuedSubmitTasks() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val scheduler = PageRenderScheduler(scope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        var cancelled = false

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) { gate.await() }
        scope.launch {
            try {
                scheduler.submit("queued", 1, RenderPriority.VISIBLE_FULL) { "never" }
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        testScheduler.runCurrent()

        scheduler.close()
        testScheduler.runCurrent()

        assertTrue(cancelled)
    }

    @Test
    fun updateFocusPage_prioritizesNearbyPageAnnotsAndDropsDistantOnes() = runTest {
        val workerScope = TestScope(StandardTestDispatcher(testScheduler))
        val scheduler = PageRenderScheduler(workerScope, maxPrefetchDistance = 8)
        val gate = CompletableDeferred<Unit>()
        val executed = mutableListOf<String>()

        scheduler.enqueue("blocker", null, RenderPriority.VISIBLE_PREVIEW) { gate.await() }
        testScheduler.runCurrent()

        scheduler.enqueue("meta:page_annots:2", 2, RenderPriority.ADJACENT_FULL) { executed += "annots:2" }
        scheduler.enqueue("meta:page_annots:9", 9, RenderPriority.ADJACENT_FULL) { executed += "annots:9" }
        scheduler.enqueue("meta:page_annots:10", 10, RenderPriority.ADJACENT_FULL) { executed += "annots:10" }
        scheduler.enqueue("full:p10", 10, RenderPriority.PREFETCH_FULL) { executed += "full:10" }
        scheduler.enqueue("prev:p12", 12, RenderPriority.PREFETCH_PREVIEW) { executed += "prev:12" }

        scheduler.updateFocusPage(10)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("annots:10", "full:10", "annots:9", "prev:12"), executed)
        scheduler.close()
    }

    private fun TestScope.runCurrentSafe() {
        testScheduler.runCurrent()
    }
}
