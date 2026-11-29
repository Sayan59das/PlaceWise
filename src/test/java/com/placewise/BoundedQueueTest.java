package com.placewise;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.placewise.TestData.awaitFinished;
import static com.placewise.TestData.awaitState;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The wait/notifyAll queue, the start gate and the thread lifecycle demo. */
@Tag("concurrency")
@Timeout(60)
class BoundedQueueTest {

    /** Waits (at most 10 s) until the condition is true. */
    private static void awaitUntil(java.util.function.BooleanSupplier condition, String description) {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Timed out waiting for " + description);
            }
            TestData.sleepOneMillisecond();
        }
    }

    private static long countInState(List<Thread> threads, Thread.State state) {
        long count = 0;
        for (Thread thread : threads) {
            if (thread.getState() == state) {
                count++;
            }
        }
        return count;
    }

    @Test
    void itIsFifoInASingleThread() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(5);
        for (int i = 0; i < 5; i++) {
            queue.put(i);
        }
        assertThat(queue.size()).isEqualTo(5);
        for (int i = 0; i < 5; i++) {
            assertThat(queue.take()).isEqualTo(i);
        }
        assertThat(queue.size()).isZero();
        assertThat(queue.capacity()).isEqualTo(5);
    }

    @Test
    void capacityMustBePositiveAndNullsAreRefused() {
        assertThatThrownBy(() -> new BoundedQueue<String>(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BoundedQueue<String>(-3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BoundedQueue<String>(1).put(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void aProducerWaitsWhileTheQueueIsFullAndResumesWhenSpaceAppears() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(2);
        queue.put(1);
        queue.put(2);
        Thread producer = new Thread(() -> {
            try {
                queue.put(3);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "producer");
        producer.start();
        awaitState(producer, Thread.State.WAITING);   // blocked in wait(): the queue is full
        assertThat(queue.size()).isEqualTo(2);          // and it really did not sneak in
        assertThat(queue.take()).isEqualTo(1);          // makes room, notifyAll wakes the producer
        awaitFinished(producer);
        assertThat(queue.take()).isEqualTo(2);
        assertThat(queue.take()).isEqualTo(3);
    }

    @Test
    void aConsumerWaitsWhileTheQueueIsEmptyAndGetsTheNextItem() throws InterruptedException {
        BoundedQueue<String> queue = new BoundedQueue<>(2);
        List<String> received = Collections.synchronizedList(new ArrayList<>());
        Thread consumer = new Thread(() -> {
            try {
                received.add(queue.take());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "consumer");
        consumer.start();
        awaitState(consumer, Thread.State.WAITING);
        queue.put("hello");
        awaitFinished(consumer);
        assertThat(received).containsExactly("hello");
    }

    @Test
    void manyBlockedProducersWokenTogetherStillRespectTheCapacity() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(1);
        queue.put(0);
        List<Thread> producers = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            int item = i;
            Thread producer = new Thread(() -> {
                try {
                    queue.put(item);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IllegalStateException e) {
                    // closed at the end of the test: fine
                }
            }, "producer-" + i);
            producers.add(producer);
            producer.start();
        }
        for (Thread producer : producers) {
            awaitState(producer, Thread.State.WAITING);
        }
        assertThat(queue.take()).isEqualTo(0); // room for exactly one; notifyAll wakes all three producers
        awaitUntil(() -> countInState(producers, Thread.State.TERMINATED) == 1
                        && countInState(producers, Thread.State.WAITING) == 2,
                "one producer to insert and the other two to go back to waiting");
        assertThat(queue.size()).as("capacity must never be exceeded").isEqualTo(1);
        queue.close(); // release the two that are still waiting
        for (Thread producer : producers) {
            awaitFinished(producer);
        }
    }

    @Test
    void manyBlockedConsumersWokenTogetherOnlyOneTakesTheItem() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(5);
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
        List<Integer> received = Collections.synchronizedList(new ArrayList<>());
        List<Thread> consumers = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            Thread consumer = new Thread(() -> {
                try {
                    Integer item = queue.take();
                    if (item != null) {
                        received.add(item);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "consumer-" + i);
            consumer.setUncaughtExceptionHandler((t, e) -> failures.add(e));
            consumers.add(consumer);
            consumer.start();
        }
        for (Thread consumer : consumers) {
            awaitState(consumer, Thread.State.WAITING);
        }
        queue.put(99); // notifyAll wakes all three consumers
        awaitUntil(() -> countInState(consumers, Thread.State.TERMINATED) >= 1
                        && countInState(consumers, Thread.State.WAITING) == 2,
                "one consumer to finish and the other two to wait again");
        assertThat(failures).as("a consumer that did not re-check the condition would crash").isEmpty();
        assertThat(received).containsExactly(99);
        queue.close();
        for (Thread consumer : consumers) {
            awaitFinished(consumer);
        }
    }

    @Test
    void closeWakesEveryWaitingConsumerWithNull() throws InterruptedException {
        BoundedQueue<String> queue = new BoundedQueue<>(2);
        List<String> results = Collections.synchronizedList(new ArrayList<>());
        List<Thread> consumers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Thread consumer = new Thread(() -> {
                try {
                    results.add(String.valueOf(queue.take()));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "consumer-" + i);
            consumers.add(consumer);
            consumer.start();
        }
        for (Thread consumer : consumers) {
            awaitState(consumer, Thread.State.WAITING);
        }
        queue.close();
        for (Thread consumer : consumers) {
            awaitFinished(consumer);
        }
        assertThat(results).containsExactly("null", "null", "null", "null");
        assertThat(queue.isClosed()).isTrue();
    }

    @Test
    void closeWakesABlockedProducerWhichThenFailsInsteadOfHanging() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(1);
        queue.put(1);
        List<Throwable> failure = Collections.synchronizedList(new ArrayList<>());
        Thread producer = new Thread(() -> {
            try {
                queue.put(2);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IllegalStateException e) {
                failure.add(e);
            }
        }, "producer");
        producer.start();
        awaitState(producer, Thread.State.WAITING);
        queue.close();
        awaitFinished(producer);
        assertThat(failure).hasSize(1);
        assertThat(failure.get(0)).isInstanceOf(IllegalStateException.class).hasMessageContaining("closed");
        assertThat(queue.size()).isEqualTo(1);
    }

    @Test
    void afterCloseConsumersStillTakeWhatIsLeftThenGetNull() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(5);
        queue.put(1);
        queue.put(2);
        queue.close();
        queue.close(); // closing twice is fine
        assertThat(queue.take()).isEqualTo(1);
        assertThat(queue.take()).isEqualTo(2);
        assertThat(queue.take()).isNull();
        assertThatThrownBy(() -> queue.put(3)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anInterruptedWaiterGetsInterruptedException() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(1);
        List<Throwable> caught = Collections.synchronizedList(new ArrayList<>());
        Thread consumer = new Thread(() -> {
            try {
                queue.take();
            } catch (InterruptedException e) {
                caught.add(e);
            }
        }, "consumer");
        consumer.start();
        awaitState(consumer, Thread.State.WAITING);
        consumer.interrupt();
        awaitFinished(consumer);
        assertThat(caught).hasSize(1);
        assertThat(caught.get(0)).isInstanceOf(InterruptedException.class);
        queue.put(7);
        assertThat(queue.take()).isEqualTo(7);
    }

    @Test
    void waitingReleasesTheMonitorSoOtherThreadsCanStillUseTheQueue() throws InterruptedException {
        BoundedQueue<Integer> queue = new BoundedQueue<>(1);
        Thread consumer = new Thread(() -> {
            try {
                queue.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "consumer");
        consumer.start();
        awaitState(consumer, Thread.State.WAITING);
        assertThat(queue.size()).isZero();
        assertThat(queue.isClosed()).isFalse();
        queue.put(1);
        awaitFinished(consumer);
    }

    @Test
    void fourProducersAndFourConsumersLoseAndDuplicateNothing() throws InterruptedException {
        int producers = 4;
        int consumers = 4;
        int perProducer = 10_000;
        BoundedQueue<Integer> queue = new BoundedQueue<>(16);
        List<List<Integer>> taken = new ArrayList<>();
        List<Thread> producerThreads = new ArrayList<>();
        List<Thread> consumerThreads = new ArrayList<>();
        for (int c = 0; c < consumers; c++) {
            List<Integer> mine = new ArrayList<>(); // each consumer writes only its own list
            taken.add(mine);
            consumerThreads.add(new Thread(() -> {
                try {
                    Integer item = queue.take();
                    while (item != null) {
                        mine.add(item);
                        item = queue.take();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "consumer-" + c));
        }
        for (int p = 0; p < producers; p++) {
            int id = p;
            producerThreads.add(new Thread(() -> {
                try {
                    for (int i = 0; i < perProducer; i++) {
                        queue.put(id * 1_000_000 + i); // encodes who made it and its sequence number
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "producer-" + p));
        }
        for (Thread consumer : consumerThreads) {
            consumer.start();
        }
        for (Thread producer : producerThreads) {
            producer.start();
        }
        for (Thread producer : producerThreads) {
            producer.join();
        }
        queue.close(); // consumers take what is left, then see "closed and empty"
        for (Thread consumer : consumerThreads) {
            consumer.join();
        }
        Set<Integer> unique = new HashSet<>();
        int total = 0;
        for (List<Integer> mine : taken) {
            total += mine.size();
            unique.addAll(mine);
            int[] last = {-1, -1, -1, -1};
            for (int value : mine) { // per consumer, one producer's items must arrive in sending order
                int producer = value / 1_000_000;
                int sequence = value % 1_000_000;
                assertThat(sequence).isGreaterThan(last[producer]);
                last[producer] = sequence;
            }
        }
        assertThat(total).as("items taken").isEqualTo(producers * perProducer);
        assertThat(unique).as("distinct items").hasSize(producers * perProducer);
        assertThat(queue.size()).isZero();
    }

    @Test
    void startGateReleasesEveryWaiterAtOnceAndStaysOpen() throws InterruptedException {
        StartGate gate = new StartGate();
        List<Thread> waiters = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Thread waiter = new Thread(() -> {
                try {
                    gate.awaitOpen();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "waiter-" + i);
            waiters.add(waiter);
            waiter.start();
        }
        for (Thread waiter : waiters) {
            awaitState(waiter, Thread.State.WAITING);
        }
        gate.open();
        for (Thread waiter : waiters) {
            awaitFinished(waiter);
        }
        gate.awaitOpen(); // already open: returns at once
        gate.open();      // opening twice is fine
    }

    @Test
    void threadLifecycleDemoShowsAllSixStatesInOrder() throws InterruptedException {
        List<Thread.State> seen = new ThreadLifecycleDemo().run();
        assertThat(seen).containsExactly(Thread.State.NEW, Thread.State.RUNNABLE, Thread.State.BLOCKED,
                Thread.State.WAITING, Thread.State.TIMED_WAITING, Thread.State.TERMINATED);
        for (Thread.State state : Thread.State.values()) {
            assertThat(ThreadLifecycleDemo.explain(state)).isNotBlank();
        }
    }
}
