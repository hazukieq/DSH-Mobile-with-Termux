package app.dsh.mobile

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** One dispatch callback outcome, independent of UI verification. */
internal class GestureCompletion {
    enum class Outcome { COMPLETED, CANCELLED, REJECTED, TIMED_OUT, INTERRUPTED }
    private val result = AtomicReference<Outcome?>(null)
    private val done = CountDownLatch(1)

    fun finish(outcome: Outcome) {
        if (result.compareAndSet(null, outcome)) done.countDown()
    }

    fun await(timeoutMs: Long): Outcome {
        try {
            if (!done.await(timeoutMs, TimeUnit.MILLISECONDS)) finish(Outcome.TIMED_OUT)
        } catch (_: InterruptedException) {
            finish(Outcome.INTERRUPTED)
            Thread.currentThread().interrupt()
        }
        return result.get()!!
    }
}
