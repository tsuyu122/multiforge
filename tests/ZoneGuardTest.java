import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.multiforge.core.scheduler.ZoneGuard;

/** Stress test of the lock, safepoint and server-thread handoff rules. No Minecraft needed. */
public final class ZoneGuardTest {

    private static long guarded;
    private static long onMain;

    public static void main(String[] args) throws Exception {
        ZoneGuard guard = ZoneGuard.get();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        Thread main = Thread.currentThread();
        int rounds = 500;
        long expectedGuarded = 0;
        long expectedMain = 0;

        for (int round = 0; round < rounds; round++) {
            List<Runnable> tasks = new ArrayList<>();
            for (int zone = 0; zone < 12; zone++) {
                long seed = round * 31L + zone;
                Random plan = new Random(seed);
                for (int i = 0; i < 50; i++) {
                    int op = plan.nextInt(10);
                    if (op < 4) {
                        expectedGuarded++;
                    } else if (op == 4) {
                        expectedMain++;
                    } else if (op == 5) {
                        expectedMain++;
                        expectedGuarded++;
                    }
                }
                tasks.add(() -> {
                    Random ops = new Random(seed);
                    for (int i = 0; i < 50; i++) {
                        int op = ops.nextInt(10);
                        if (op < 4) {
                            guard.lock();
                            guard.lock();
                            guarded++; // unsynchronised on purpose: only the guard protects it
                            COUNTED.incrementAndGet();
                            guard.unlock();
                            guard.unlock();
                        } else if (op == 4) {
                            guard.runOnMain(() -> {
                                check(Thread.currentThread() == main, "handoff ran off the server thread");
                                return onMain++;
                            });
                        } else if (op == 5) {
                            // Handoff while holding the lock: the deadlock the old design had.
                            guard.lock();
                            guarded++;
                            COUNTED.incrementAndGet();
                            guard.runOnMain(() -> onMain++);
                            guard.unlock();
                        } else if (op == 6 && i == 25) {
                            guard.lock();
                            throw new IllegalStateException("expected: a worker dies holding the lock");
                        }
                        guard.safepoint();
                    }
                });
            }
            // A dying task skips its remaining operations, so only count rounds without one.
            guard.run(wrap(tasks), pool);
        }
        pool.shutdown();
        check(guarded <= expectedGuarded && guarded > expectedGuarded / 2, "guarded " + guarded + "/" + expectedGuarded);
        check(onMain <= expectedMain && onMain > expectedMain / 2, "onMain " + onMain + "/" + expectedMain);
        check(guarded == COUNTED.get(), "lost updates: " + guarded + " != " + COUNTED.get());
        check(guard.stuckReports.get() == 0, "stuck");
        check(!ZoneGuard.inZone(), "main thread marked as worker");
        System.out.println("ZoneGuardTest OK: rounds=" + rounds + " handoffs=" + guard.handoffs.get()
            + " contendedLocks=" + guard.contendedLocks.get());
    }

    private static final java.util.concurrent.atomic.AtomicLong COUNTED = new java.util.concurrent.atomic.AtomicLong();
    private static List<Runnable> wrap(List<Runnable> tasks) {
        List<Runnable> out = new ArrayList<>();
        for (Runnable task : tasks) {
            out.add(() -> {
                try {
                    task.run();
                } catch (IllegalStateException expected) {
                    if (!expected.getMessage().startsWith("expected")) {
                        throw expected;
                    }
                }
            });
        }
        return out;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
