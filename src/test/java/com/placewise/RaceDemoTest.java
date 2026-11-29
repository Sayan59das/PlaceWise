package com.placewise;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("concurrency")
@Timeout(120)
class RaceDemoTest {

    /**
     * A "window" that makes the bad interleaving certain: each racer waits inside it until the other one
     * has also passed the check, so both take the last seat.
     */
    private static class Rendezvous implements Runnable {

        private final int parties;
        private int arrived = 0; // only used while holding the lock of "this"

        Rendezvous(int parties) {
            this.parties = parties;
        }

        @Override
        public synchronized void run() {
            arrived++;
            notifyAll();
            long deadline = System.nanoTime() + 10_000_000_000L;
            while (arrived < parties) {
                long left = (deadline - System.nanoTime()) / 1_000_000;
                if (left <= 0) {
                    throw new AssertionError("the other racer never arrived");
                }
                try {
                    wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    @Test
    void theUnsafeAllocatorOversellsForSureWhenTwoThreadsInterleave() throws InterruptedException {
        RaceDemo oneSeatTwoThreads = new RaceDemo(2, 1, 1, 1, 0, 1L);
        int[] granted = oneSeatTwoThreads.runWorkload(new UnsafeSeatAllocator(new int[] {1}, new Rendezvous(2)));
        assertThat(granted[0]).as("seats handed out for ONE real seat").isEqualTo(2);
    }

    @Test
    void theSafeAllocatorNeverOversellsUnderTheSameWorkload() throws InterruptedException {
        RaceDemo oneSeatTwoThreads = new RaceDemo(2, 1, 1, 1, 0, 1L);
        int[] granted = oneSeatTwoThreads.runWorkload(new SafeSeatAllocator(new int[] {1}, RaceDemo.pause(0)));
        assertThat(granted[0]).isEqualTo(1);
    }

    @Test
    void sameWorkloadUnsafeIsNotEqualToSafe() throws InterruptedException {
        RaceDemo demo = new RaceDemo(RaceDemo.DEFAULT_THREADS, RaceDemo.DEFAULT_COMPANIES, RaceDemo.DEFAULT_SEATS,
                RaceDemo.DEFAULT_ATTEMPTS, RaceDemo.DEFAULT_WINDOW_MILLIS, RaceDemo.DEFAULT_SEED);
        for (int attempt = 1; attempt <= 20; attempt++) { // the race is overwhelmingly likely; allow retries anyway
            demo.run();
            assertThat(demo.getSafeOversold()).as("safe allocator, attempt %d", attempt).isZero();
            assertThat(demo.getSafeGranted()).as("every seat is sold exactly once").isEqualTo(6);
            if (demo.getUnsafeOversold() > 0) {
                break;
            }
        }
        assertThat(demo.getUnsafeOversold()).as("unsafe allocator oversold seats").isPositive();
        assertThat(demo.getUnsafeGranted()).isGreaterThan(demo.getSafeGranted());
        assertThat(demo.getTotalSeats()).isEqualTo(6);
        assertThat(demo.getAttempts()).isEqualTo(160);
        assertThat(demo.lines()).hasSize(3);
        assertThat(demo.lines().get(0)).isEqualTo("Workload: 8 threads x 20 attempts = 160 attempts for 6 seats "
                + "(3 companies x 2)");
        assertThat(demo.lines().get(1)).startsWith("UNSAFE").contains("oversold " + demo.getUnsafeOversold());
        assertThat(demo.lines().get(2)).startsWith("SAFE").endsWith("oversold 0");
    }

    @Test
    void sixteenThreadsHammeringTheSafeAllocatorSellExactlyTheSeats() throws InterruptedException {
        RaceDemo demo = new RaceDemo(16, 4, 25, 1_000, 0, 5L);
        SafeSeatAllocator safe = new SafeSeatAllocator(new int[] {25, 25, 25, 25}, RaceDemo.pause(0));
        int[] granted = demo.runWorkload(safe);
        assertThat(granted).containsExactly(25, 25, 25, 25);
        for (int c = 0; c < 4; c++) {
            assertThat(safe.seatsLeft(c)).isZero();
        }
        assertThat(new UnsafeSeatAllocator(new int[] {0}, RaceDemo.pause(0)).tryAllocate(0)).isFalse();
    }

    @Test
    void pauseSleepsAtLeastTheRequestedTimeAndKeepsAnInterrupt() {
        long before = System.nanoTime();
        RaceDemo.pause(20).run();
        assertThat((System.nanoTime() - before) / 1_000_000).isGreaterThanOrEqualTo(15);
        RaceDemo.pause(0).run(); // just yields
        Thread.currentThread().interrupt();
        RaceDemo.pause(50).run();
        assertThat(Thread.interrupted()).as("interrupt flag restored, then cleared here").isTrue();
    }

    @ParameterizedTest
    @CsvSource({"1,3,2,20,5", "65,3,2,20,5", "8,0,2,20,5", "8,21,2,20,5", "8,3,0,20,5", "8,3,2,0,5", "8,3,2,20,-1",
            "8,3,2,20,101", "8,3,10001,20,5"})
    void invalidRaceSettingsAreRefused(int threads, int companies, int seats, int attempts, int window) {
        assertThatThrownBy(() -> new RaceDemo(threads, companies, seats, attempts, window, 1L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
