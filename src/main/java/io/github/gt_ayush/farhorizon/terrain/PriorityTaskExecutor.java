package io.github.gt_ayush.farhorizon.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class PriorityTaskExecutor {
    private final ThreadPoolExecutor executor;
    private final List<PriorityTask<?>> tasks = new ArrayList<>();
    private final AtomicLong sequence = new AtomicLong();

    public PriorityTaskExecutor(int workerCount, int queueCapacity, String threadNamePrefix) {
        if (workerCount <= 0) {
            throw new IllegalArgumentException("Worker count must be positive");
        }
        BoundedPriorityQueue queue = new BoundedPriorityQueue(queueCapacity);
        Objects.requireNonNull(threadNamePrefix, "threadNamePrefix");
        if (threadNamePrefix.isBlank()) {
            throw new IllegalArgumentException("Thread name prefix must not be blank");
        }

        AtomicLong threadNumber = new AtomicLong();
        ThreadFactory threadFactory = task -> {
            Thread thread = new Thread(
                    task, threadNamePrefix + "-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        executor = new ThreadPoolExecutor(
                workerCount,
                workerCount,
                0L,
                TimeUnit.MILLISECONDS,
                queue,
                threadFactory,
                new ThreadPoolExecutor.AbortPolicy());
    }

    public <T> Future<T> submit(
            int priority,
            Callable<T> task,
            Consumer<Future<T>> completionHandler) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(completionHandler, "completionHandler");

        PriorityTask<T> prioritizedTask = new PriorityTask<>(
                priority, sequence.getAndIncrement(), task, completionHandler);
        synchronized (tasks) {
            if (executor.isShutdown()) {
                throw new RejectedExecutionException("The task executor is shut down");
            }
            tasks.add(prioritizedTask);
            try {
                executor.execute(prioritizedTask);
            } catch (RejectedExecutionException exception) {
                tasks.remove(prioritizedTask);
                throw exception;
            }
        }
        return prioritizedTask;
    }

    public void shutdownNow() {
        synchronized (tasks) {
            executor.shutdown();
            List<PriorityTask<?>> tasksToCancel = List.copyOf(tasks);
            tasksToCancel.forEach(task -> task.cancel(true));
            executor.shutdownNow();
        }
    }

    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return executor.awaitTermination(timeout, unit);
    }

    private final class PriorityTask<T> extends FutureTask<T>
            implements Comparable<PriorityTask<?>> {
        private final int priority;
        private final long order;
        private final Consumer<Future<T>> completionHandler;

        private PriorityTask(
                int priority,
                long order,
                Callable<T> task,
                Consumer<Future<T>> completionHandler) {
            super(task);
            this.priority = priority;
            this.order = order;
            this.completionHandler = completionHandler;
        }

        @Override
        public int compareTo(PriorityTask<?> other) {
            int priorityOrder = Integer.compare(other.priority, priority);
            return priorityOrder != 0 ? priorityOrder : Long.compare(order, other.order);
        }

        @Override
        protected void done() {
            synchronized (tasks) {
                tasks.remove(this);
            }
            executor.remove(this);
            completionHandler.accept(this);
        }
    }

    private static final class BoundedPriorityQueue extends PriorityBlockingQueue<Runnable> {
        private final int capacity;

        private BoundedPriorityQueue(int capacity) {
            if (capacity <= 0) {
                throw new IllegalArgumentException("Queue capacity must be positive");
            }
            this.capacity = capacity;
        }

        @Override
        public synchronized boolean offer(Runnable task) {
            if (size() >= capacity) {
                return false;
            }
            return super.offer(task);
        }
    }
}
