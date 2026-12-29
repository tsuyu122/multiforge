package net.multiforge.core.scheduler;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Rules that let several zone workers tick one world without corrupting it or deadlocking.
 *
 * <ul>
 *   <li>Reads run concurrently.</li>
 *   <li>Every change to state shared between zones takes one reentrant world lock. There is only
 *       one, so there is no lock order to get wrong.</li>
 *   <li>Work only the server thread may do (loading a chunk, changing dimension) is handed to it
 *       with {@link #runOnMain}. The server thread runs it once every other worker is parked:
 *       waiting for the lock, waiting at a {@link #safepoint}, or finished.</li>
 * </ul>
 *
 * A worker waiting for anything counts as parked, so the server thread can never be waiting for a
 * worker that is waiting for the server thread. Every method is a no-op outside a zone worker.
 */
public final class ZoneGuard {

    private static final ZoneGuard INSTANCE = new ZoneGuard();
    private static final long STUCK_NANOS = 10_000_000_000L;

    private static final ThreadLocal<State> STATE = new ThreadLocal<>();

    private static final class State {
        int lockDepth;
    }

    private static final class Request {
        final Supplier<?> work;
        Object result;
        Throwable error;
        boolean done;

        Request(Supplier<?> work) {
            this.work = work;
        }
    }

    private final Object monitor = new Object();
    private final ArrayDeque<Request> requests = new ArrayDeque<>();
    /** Workers executing right now; parked and finished ones are not counted. */
    private int running;
    private int unfinished;
    /** Requests queued or being served. Parked workers stay parked while it is above zero. */
    private int pending;
    private Thread lockOwner;

    public final AtomicLong handoffs = new AtomicLong();
    public final AtomicLong contendedLocks = new AtomicLong();
    public final AtomicLong stuckReports = new AtomicLong();

    public static ZoneGuard get() {
        return INSTANCE;
    }

    public static boolean inZone() {
        return STATE.get() != null;
    }

    /**
     * Runs the tasks on {@code pool} and serves their requests on the calling thread until all
     * finished. It never gives up early: resuming the server thread while a worker is still
     * changing the world would corrupt it.
     */
    public void run(List<? extends Runnable> tasks, Executor pool) {
        synchronized (monitor) {
            if (unfinished != 0) {
                throw new IllegalStateException("ZoneGuard.run is not reentrant");
            }
            unfinished = tasks.size();
        }
        for (Runnable task : tasks) {
            pool.execute(() -> work(task));
        }
        long lastProgress = System.nanoTime();
        boolean interrupted = false;
        while (true) {
            Request request = null;
            synchronized (monitor) {
                if (!requests.isEmpty() && running == 0) {
                    request = requests.poll();
                } else if (unfinished == 0) {
                    break;
                } else {
                    try {
                        monitor.wait(50L);
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            if (request != null) {
                serve(request);
                lastProgress = System.nanoTime();
            } else if (System.nanoTime() - lastProgress > STUCK_NANOS) {
                reportStuck();
                lastProgress = System.nanoTime();
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void work(Runnable task) {
        State state = new State();
        STATE.set(state);
        synchronized (monitor) {
            awaitNoRequests();
            running++;
        }
        try {
            task.run();
        } finally {
            releaseAll();
            STATE.remove();
            synchronized (monitor) {
                running--;
                unfinished--;
                monitor.notifyAll();
            }
        }
    }

    private void serve(Request request) {
        try {
            request.result = request.work.get();
        } catch (Throwable t) {
            request.error = t;
        }
        synchronized (monitor) {
            request.done = true;
            monitor.notifyAll();
        }
    }

    /** Called between two objects: lets the server thread serve a waiting request. */
    public void safepoint() {
        if (STATE.get() == null) {
            return;
        }
        synchronized (monitor) {
            if (pending == 0) {
                return;
            }
            running--;
            monitor.notifyAll();
            awaitNoRequests();
            running++;
        }
    }

    public void lock() {
        State state = STATE.get();
        if (state == null) {
            return;
        }
        if (state.lockDepth++ > 0) {
            return;
        }
        Thread me = Thread.currentThread();
        synchronized (monitor) {
            if (lockOwner != null || pending > 0) {
                contendedLocks.incrementAndGet();
                running--;
                monitor.notifyAll();
                while (lockOwner != null || pending > 0) {
                    await();
                }
                running++;
            }
            lockOwner = me;
        }
    }

    public void unlock() {
        State state = STATE.get();
        if (state == null || state.lockDepth == 0) {
            return;
        }
        if (--state.lockDepth == 0) {
            synchronized (monitor) {
                lockOwner = null;
                monitor.notifyAll();
            }
        }
    }

    /** Drops the lock whatever its depth; an exception skips the matching unlock calls. */
    public void releaseAll() {
        State state = STATE.get();
        if (state != null && state.lockDepth > 0) {
            state.lockDepth = 1;
            unlock();
        }
    }

    /** Runs {@code work} on the server thread while every other worker is parked. */
    @SuppressWarnings("unchecked")
    public <T> T runOnMain(Supplier<T> work) {
        if (STATE.get() == null) {
            return work.get();
        }
        Request request = new Request(work);
        handoffs.incrementAndGet();
        synchronized (monitor) {
            pending++;
            requests.add(request);
            running--;
            monitor.notifyAll();
            while (!request.done) {
                await();
            }
            running++;
            pending--;
            monitor.notifyAll();
        }
        if (request.error instanceof RuntimeException) {
            throw (RuntimeException) request.error;
        }
        if (request.error instanceof Error) {
            throw (Error) request.error;
        }
        if (request.error != null) {
            throw new IllegalStateException("Server thread task failed", request.error);
        }
        return (T) request.result;
    }

    private void awaitNoRequests() {
        while (pending > 0) {
            await();
        }
    }

    /** Callers hold the monitor and loop on their condition. */
    private void await() {
        try {
            monitor.wait();
        } catch (InterruptedException e) {
            // Leaving early would let this worker run while the server thread changes the world.
        }
    }

    private void reportStuck() {
        stuckReports.incrementAndGet();
        List<String> lines = new ArrayList<>();
        for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            if (e.getKey().getName().startsWith("MultiForge-Region-")) {
                StringBuilder sb = new StringBuilder(e.getKey().getName());
                for (StackTraceElement frame : e.getValue()) {
                    sb.append("\n\tat ").append(frame);
                }
                lines.add(sb.toString());
            }
        }
        System.err.println("[MultiForge] Zone workers made no progress for 10s:\n" + String.join("\n", lines));
    }
}
