package app.dsh.mobile

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class GestureCompletionTest {
    @Test fun `next action cannot proceed until completion callback`() {
        val completion = GestureCompletion()
        val entered = CountDownLatch(1)
        val worker = Executors.newSingleThreadExecutor()
        try {
            val future = worker.submit<GestureCompletion.Outcome> { entered.countDown(); completion.await(2_000) }
            assertTrue(entered.await(1, TimeUnit.SECONDS))
            assertFalse(future.isDone)
            completion.finish(GestureCompletion.Outcome.COMPLETED)
            assertEquals(GestureCompletion.Outcome.COMPLETED, future.get(1, TimeUnit.SECONDS))
        } finally { worker.shutdownNow() }
    }
    @Test fun `cancellation or rejection cannot become a later success`() {
        for (outcome in listOf(GestureCompletion.Outcome.CANCELLED, GestureCompletion.Outcome.REJECTED)) {
            val completion = GestureCompletion()
            completion.finish(outcome)
            completion.finish(GestureCompletion.Outcome.COMPLETED)
            assertEquals(outcome, completion.await(10))
        }
    }
    @Test fun `missing callback times out and ignores a late callback`() {
        val completion = GestureCompletion()
        assertEquals(GestureCompletion.Outcome.TIMED_OUT, completion.await(1))
        completion.finish(GestureCompletion.Outcome.COMPLETED)
        assertEquals(GestureCompletion.Outcome.TIMED_OUT, completion.await(1))
    }
    @Test fun `interruption is retained instead of being reported as completion`() {
        val completion = GestureCompletion()
        try {
            Thread.currentThread().interrupt()
            assertEquals(GestureCompletion.Outcome.INTERRUPTED, completion.await(100))
            assertTrue(Thread.currentThread().isInterrupted)
        } finally { Thread.interrupted() }
    }
}
