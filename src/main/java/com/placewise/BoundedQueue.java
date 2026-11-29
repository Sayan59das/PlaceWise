package com.placewise;

import java.util.LinkedList;

/**
 * A queue with a fixed capacity, shared by producer and consumer threads (producer-consumer).
 * Every method is synchronized on the queue itself.
 *
 * - wait() sits inside a while loop, not an if: a thread can wake up without a reason, or after another
 *   thread already took the item, so the condition must be checked again.
 * - notifyAll(), not notify(): producers and consumers wait on the same monitor, so a single notify
 *   could wake the wrong kind of thread.
 * - close() lets consumers take what is left; after that take() returns null, which means "stop".
 */
public class BoundedQueue<T> {

    private final LinkedList<T> items = new LinkedList<>();
    private final int capacity;
    private boolean closed = false; // only used while holding the lock of "this"

    public BoundedQueue(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1: " + capacity);
        }
        this.capacity = capacity;
    }

    public synchronized void put(T item) throws InterruptedException {
        if (item == null) {
            throw new NullPointerException("item");
        }
        while (items.size() == capacity && !closed) {
            wait(); // full: sleep (this releases the lock) until a consumer makes space
        }
        if (closed) {
            throw new IllegalStateException("The queue is closed");
        }
        items.addLast(item);
        notifyAll(); // wake consumers waiting for an item
    }

    /** The next item, or null when the queue is closed and empty ("no more work"). */
    public synchronized T take() throws InterruptedException {
        while (items.isEmpty() && !closed) {
            wait(); // empty: sleep until a producer adds something
        }
        if (items.isEmpty()) {
            return null; // closed and nothing left
        }
        T item = items.removeFirst();
        notifyAll(); // wake producers waiting for space
        return item;
    }

    public synchronized void close() {
        closed = true;
        notifyAll();
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    public synchronized int size() {
        return items.size();
    }

    public int capacity() {
        return capacity;
    }
}
