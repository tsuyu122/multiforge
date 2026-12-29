import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.multiforge.core.MultiForgeConfig;
import net.multiforge.core.compute.ComputeBackend;
import net.multiforge.core.compute.JavaParallelBackend;
import net.multiforge.core.metrics.TickMetrics;
import net.multiforge.core.region.ZoneGrid;
import net.multiforge.core.scheduler.AdaptiveTickExecutor;

/**
 * Standalone unit tests for MultiForge core subsystems (Config, ZoneGrid, TickExecutor,
 * TickMetrics, JavaParallelBackend, and PanamaCpuBackend when preview native access is active).
 */
public final class MultiForgeUnitTest {

    public static void main(String[] args) throws Exception {
        System.out.println("=== MultiForge Unit Tests (Java " + System.getProperty("java.version") + ") ===");
        testConfigTomlRoundTrip();
        testZoneGrid();
        testPoolsReachConfiguredSize();
        testPoolsResize();
        testMetricsWindow();
        testPumpWaitsForAStall();
        testAbandonedWorkIsCancelled();
        testComputeBackends();
        System.out.println("ALL_UNIT_TESTS_PASSED");
    }

    private static void testConfigTomlRoundTrip() throws Exception {
        Path tmp = Files.createTempFile("multiforge-cfg-", ".toml");
        try {
            MultiForgeConfig cfg = new MultiForgeConfig();
            cfg.entityParallelThreshold = 96;
            cfg.parallelMobTicking = true;
            cfg.zoneThreads = 12;
            cfg.entityDenylist = "minecraft:player,minecraft:villager,minecraft:iron_golem";
            Files.write(tmp, cfg.toToml().getBytes("UTF-8"));

            MultiForgeConfig loaded = MultiForgeConfig.loadOrCreate(tmp);
            assertTrue(loaded.entityParallelThreshold == 96, "entityParallelThreshold mismatch");
            assertTrue(loaded.parallelMobTicking, "parallelMobTicking mismatch");
            assertTrue(loaded.effectiveZoneThreads() == 12, "zoneThreads mismatch");
            assertTrue(loaded.isEntityDenylisted("minecraft:iron_golem"), "denylist missing iron_golem");
            assertTrue(!loaded.isEntityDenylisted("minecraft:tnt"), "denylist shouldn't contain tnt");

            byte[] handWritten = "# my note\n[general]\nenabled = false\n".getBytes("UTF-8");
            Files.write(tmp, handWritten);
            assertTrue(!MultiForgeConfig.loadOrCreate(tmp).enabled, "enabled=false not read");
            assertTrue(Arrays.equals(handWritten, Files.readAllBytes(tmp)), "existing config file was rewritten");
            System.out.println("[PASS] testConfigTomlRoundTrip");
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void testZoneGrid() {
        java.util.Random random = new java.util.Random(7L);
        java.util.List<int[]> chunks = new java.util.ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            chunks.add(new int[] { random.nextInt(200) - 100, random.nextInt(200) - 100 });
        }
        for (int side = 2; side <= 5; side++) {
            List<List<List<int[]>>> phases = ZoneGrid.partition(chunks, c -> c[0], c -> c[1], side);
            int seen = 0;
            for (List<List<int[]>> zones : phases) {
                for (int a = 0; a < zones.size(); a++) {
                    seen += zones.get(a).size();
                    for (int b = a + 1; b < zones.size(); b++) {
                        for (int[] p : zones.get(a)) {
                            for (int[] q : zones.get(b)) {
                                int gap = Math.max(Math.abs(p[0] - q[0]), Math.abs(p[1] - q[1]));
                                assertTrue(gap > side, "zones of one phase are " + gap + " chunks apart, side " + side);
                            }
                        }
                    }
                }
            }
            assertTrue(seen == chunks.size(), "partition lost or duplicated items: " + seen);
        }
        System.out.println("[PASS] testZoneGrid");
    }

    private static void testPoolsReachConfiguredSize() {
        MultiForgeConfig cfg = new MultiForgeConfig();
        cfg.computeWorkerThreads = 12;
        TickMetrics metrics = new TickMetrics();
        try (AdaptiveTickExecutor exec = new AdaptiveTickExecutor(cfg, metrics)) {
            // Every slice blocks until all 12 are running, which only works with 12 live threads.
            java.util.concurrent.CountDownLatch all = new java.util.concurrent.CountDownLatch(12);
            AtomicInteger met = new AtomicInteger();
            exec.runParallelSlices(12, slice -> {
                all.countDown();
                try {
                    if (all.await(2L, java.util.concurrent.TimeUnit.SECONDS)) {
                        met.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, null);
            assertTrue(met.get() == 12, "Compute pool ran fewer than 12 threads at once (" + met.get() + " slices met)");
            assertTrue(exec.runParallelSlices(4, slice -> { }, null), "successful slices reported as failed");
            assertTrue(!exec.runParallelSlices(4, slice -> {
                if (slice == 2) {
                    throw new IllegalStateException("Simulated slice failure");
                }
            }, null), "failed slice reported as success");
            System.out.println("[PASS] testPoolsReachConfiguredSize");
        }
    }

    private static void testPoolsResize() {
        MultiForgeConfig cfg = new MultiForgeConfig();
        cfg.computeWorkerThreads = 4;
        try (AdaptiveTickExecutor exec = new AdaptiveTickExecutor(cfg, new TickMetrics())) {
            java.util.concurrent.ThreadPoolExecutor pool = (java.util.concurrent.ThreadPoolExecutor) exec.computePool();
            for (int threads : new int[] { 9, 2, 6 }) {
                cfg.computeWorkerThreads = threads;
                exec.resizePools();
                assertTrue(pool.getCorePoolSize() == threads && pool.getMaximumPoolSize() == threads,
                    "compute pool did not resize to " + threads);
            }
            assertTrue(exec.runParallelSlices(6, slice -> { }, null), "pool unusable after resizing");
            System.out.println("[PASS] testPoolsResize");
        }
    }

    private static void testAbandonedWorkIsCancelled() throws Exception {
        MultiForgeConfig cfg = new MultiForgeConfig();
        cfg.regionTimeoutMs = 1000L;
        try (AdaptiveTickExecutor exec = new AdaptiveTickExecutor(cfg, new TickMetrics())) {
            java.util.concurrent.CountDownLatch sawCancel = new java.util.concurrent.CountDownLatch(2);
            exec.runParallelSlices(2, slice -> {
                long end = System.nanoTime() + 3_000_000_000L;
                while (System.nanoTime() < end) {
                    if (AdaptiveTickExecutor.isCancelled()) {
                        sawCancel.countDown();
                        return;
                    }
                    Thread.yield();
                }
            }, null);
            assertTrue(sawCancel.await(1L, java.util.concurrent.TimeUnit.SECONDS), "abandoned slices were not cancelled");
            System.out.println("[PASS] testAbandonedWorkIsCancelled");
        }
    }

    private static void testPumpWaitsForAStall() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        BooleanSupplier pump = AdaptiveTickExecutor.afterStall(() -> {
            calls.incrementAndGet();
            return true;
        }, 200L);
        assertTrue(!pump.getAsBoolean() && calls.get() == 0, "pump ran before the dispatch stalled");
        Thread.sleep(250L);
        assertTrue(pump.getAsBoolean() && calls.get() == 1, "pump did not run after the stall");
        System.out.println("[PASS] testPumpWaitsForAStall");
    }

    private static void testMetricsWindow() {
        TickMetrics m = new TickMetrics();
        for (int i = 0; i < 100; i++) {
            m.recordTickMs(10.0);
        }
        TickMetrics.Snapshot s = m.snapshot();
        assertTrue(Math.abs(s.avg5sMs - 10.0) < 0.01, "avg5sMs should be 10.0");
        assertTrue(Math.abs(s.tps - 20.0) < 0.01, "TPS should be 20.0");
        m.addParallelEntityTicks(1L);
        m.addSequentialEntityTicks(3L);
        assertTrue(Math.abs(m.parallelEntityShare() - 25.0) < 0.001, "parallel share should be 25%");
        m.incWorkerErrors();
        m.incChunkLookupErrors();
        assertTrue(m.getChunkLookupErrors() == 1L && m.getWorkerErrors() == 1L, "error counters");
        m.reset();
        assertTrue(m.getWorkerErrors() == 0L && m.getChunkLookupErrors() == 0L && m.snapshot().totalTicks == 0L,
            "reset left data behind");
        System.out.println("[PASS] testMetricsWindow");
    }

    private static void testComputeBackends() throws Exception {
        int gx = 64, gy = 64, gz = 64;
        byte[] grid = new byte[gx * gy * gz];
        Arrays.fill(grid, 0, 32 * gz * gx, (byte) 6);

        int count = 256;
        float[] px = new float[count];
        float[] py = new float[count];
        float[] pz = new float[count];
        float[] rad = new float[count];
        for (int i = 0; i < count; i++) {
            px[i] = 16.0f + (i & 31);
            py[i] = 33.0f;
            pz[i] = 16.0f + ((i >> 5) & 31);
            rad[i] = 4.0f;
        }
        byte[] outJava = new byte[grid.length];

        MultiForgeConfig cfg = new MultiForgeConfig();
        try (AdaptiveTickExecutor exec = new AdaptiveTickExecutor(cfg, new TickMetrics())) {
            JavaParallelBackend javaBackend = new JavaParallelBackend(exec.computePool());
            long t0 = System.nanoTime();
            int hitsJava = javaBackend.raymarchExplosions(grid, gx, gy, gz, px, py, pz, rad, count, outJava, cfg.effectiveComputeThreads());
            double javaMs = (System.nanoTime() - t0) / 1_000_000.0;
            assertTrue(hitsJava > 1000, "JavaParallelBackend destroyed too few blocks: " + hitsJava);
            System.out.println(String.format("[PASS] JavaParallelBackend: %d blocks destroyed in %.2f ms", hitsJava, javaMs));

            // Test Java 21 PanamaCpuBackend if available in current JVM invocation
            String propLib = System.getProperty("multiforge.native.lib", "");
            Path nativeLib = propLib.isEmpty()
                ? Paths.get("build/classes/natives/linux-x86_64/libmultiforge_native.so")
                : Paths.get(propLib);
            if (!Files.isRegularFile(nativeLib)) {
                nativeLib = Paths.get("natives/linux-x86_64/libmultiforge_native.so");
            }
            if (Files.isRegularFile(nativeLib)) {
                try {
                    Class<?> cls = Class.forName("net.multiforge.core.compute.PanamaCpuBackend");
                    ComputeBackend panama = (ComputeBackend) cls.getConstructor(Path.class).newInstance(nativeLib);
                    try (ComputeBackend p = panama) {
                        byte[] outNative = new byte[grid.length];
                        long t1 = System.nanoTime();
                        int hitsNative = p.raymarchExplosions(grid, gx, gy, gz, px, py, pz, rad, count, outNative, cfg.effectiveComputeThreads());
                        double nativeMs = (System.nanoTime() - t1) / 1_000_000.0;
                        assertTrue(hitsNative == hitsJava, "Native hits (" + hitsNative + ") != Java hits (" + hitsJava + ")");
                        assertTrue(Arrays.equals(outNative, outJava), "Native destroyed mask differs from Java mask!");

                        System.out.println(String.format("[PASS] PanamaCpuBackend (%s): %d blocks destroyed in %.2f ms (parity 100%%)", p.name(), hitsNative, nativeMs));
                    }
                } catch (AssertionError ae) {
                    throw ae;
                } catch (Throwable t) {
                    Throwable c = t.getCause() != null ? t.getCause() : t;
                    System.out.println("[INFO] PanamaCpuBackend skipped in this JVM mode (" + c.getClass().getSimpleName() + ": " + c.getMessage() + ")");
                }
            }
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("ASSERTION FAILED: " + msg);
        }
    }
}
