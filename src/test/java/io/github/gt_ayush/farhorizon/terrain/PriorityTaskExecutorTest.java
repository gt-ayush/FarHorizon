package io.github.gt_ayush.farhorizon.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class PriorityTaskExecutorTest {
    @Test
    void queuedTasksRunByPriorityAndPreserveSubmissionOrderForTies() throws Exception {
        PriorityTaskExecutor executor = new PriorityTaskExecutor(1, 3, "priority-test");
        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        List<String> executionOrder = Collections.synchronizedList(new ArrayList<>());
        try {
            Future<Void> blocker = executor.submit(0, () -> {
                blockerStarted.countDown();
                releaseBlocker.await();
                return null;
            }, ignored -> {});
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS));

            Future<Void> low = executor.submit(1, () -> {
                executionOrder.add("low");
                return null;
            }, ignored -> {});
            Future<Void> firstHigh = executor.submit(5, () -> {
                executionOrder.add("first-high");
                return null;
            }, ignored -> {});
            Future<Void> secondHigh = executor.submit(5, () -> {
                executionOrder.add("second-high");
                return null;
            }, ignored -> {});

            releaseBlocker.countDown();
            blocker.get(5, TimeUnit.SECONDS);
            low.get(5, TimeUnit.SECONDS);
            firstHigh.get(5, TimeUnit.SECONDS);
            secondHigh.get(5, TimeUnit.SECONDS);

            assertEquals(List.of("first-high", "second-high", "low"), executionOrder);
        } finally {
            releaseBlocker.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void boundsQueuedWorkAndCancellationFreesQueueCapacity() throws Exception {
        PriorityTaskExecutor executor = new PriorityTaskExecutor(1, 1, "bounded-test");
        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        try {
            Future<Void> blocker = executor.submit(0, () -> {
                blockerStarted.countDown();
                releaseBlocker.await();
                return null;
            }, ignored -> {});
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS));

            Future<Integer> cancelled = executor.submit(0, () -> 1, ignored -> {});
            assertThrows(RejectedExecutionException.class,
                    () -> executor.submit(0, () -> 2, ignored -> {}));
            assertTrue(cancelled.cancel(true));

            Future<Integer> replacement = executor.submit(0, () -> 3, ignored -> {});
            releaseBlocker.countDown();
            blocker.get(5, TimeUnit.SECONDS);

            assertTrue(cancelled.isCancelled());
            assertEquals(3, replacement.get(5, TimeUnit.SECONDS));
        } finally {
            releaseBlocker.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void exposesTaskFailuresAndCancelsRunningAndQueuedWorkOnShutdown() throws Exception {
        PriorityTaskExecutor failingExecutor = new PriorityTaskExecutor(1, 1, "failure-test");
        Future<Integer> failed = failingExecutor.submit(
                0,
                () -> {
                    throw new IllegalStateException("expected failure");
                },
                ignored -> {});
        assertThrows(ExecutionException.class, () -> failed.get(5, TimeUnit.SECONDS));
        failingExecutor.shutdownNow();
        assertTrue(failingExecutor.awaitTermination(5, TimeUnit.SECONDS));

        PriorityTaskExecutor executor = new PriorityTaskExecutor(1, 1, "shutdown-test");
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch taskInterrupted = new CountDownLatch(1);
        Future<Void> running = executor.submit(0, () -> {
            taskStarted.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException exception) {
                taskInterrupted.countDown();
                throw exception;
            }
            return null;
        }, ignored -> {});
        assertTrue(taskStarted.await(5, TimeUnit.SECONDS));
        Future<Void> queued = executor.submit(0, () -> null, ignored -> {});

        executor.shutdownNow();

        assertTrue(taskInterrupted.await(5, TimeUnit.SECONDS));
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        assertTrue(running.isCancelled());
        assertTrue(queued.isCancelled());
        assertThrows(RejectedExecutionException.class,
                () -> executor.submit(0, () -> null, ignored -> {}));
    }
}
