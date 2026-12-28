package net.multiforge.modern;

import java.nio.file.Paths;
import net.multiforge.core.MultiForgeConfig;
import net.multiforge.core.metrics.TickMetrics;
import net.multiforge.core.scheduler.AdaptiveTickExecutor;

/** Settings, metrics and worker pool shared by the 1.18+ builds. */
public final class ModernEngine {

    private static ModernEngine instance;

    private final ModernSettings settings;
    private final TickMetrics metrics = new TickMetrics();
    private final AdaptiveTickExecutor executor;
    private final int threads;

    /**
     * An installed mod whose physics breaks on workers (its collision code keeps shared state), or
     * null. Set once by the loader entry point; MultiForge stays off while it is there.
     */
    public static volatile String blockedBy;

    private ModernEngine() {
        this.settings = ModernSettings.load(Paths.get("config", "multiforge.properties"));
        if (blockedBy != null) {
            settings.enabled = false;
        }
        MultiForgeConfig config = new MultiForgeConfig();
        config.computeWorkerThreads = settings.computeThreads;
        config.regionTimeoutMs = settings.timeoutMs;
        this.threads = config.effectiveComputeThreads();
        this.executor = new AdaptiveTickExecutor(config, metrics);
    }

    public static synchronized ModernEngine get() {
        if (instance == null) {
            instance = new ModernEngine();
        }
        return instance;
    }

    /** Stops the workers; the next {@link #get()} rereads the settings. */
    public static synchronized void shutdown() {
        if (instance != null) {
            instance.executor.close();
            instance = null;
        }
    }

    public ModernSettings settings() {
        return settings;
    }

    public TickMetrics metrics() {
        return metrics;
    }

    public AdaptiveTickExecutor executor() {
        return executor;
    }

    public int threads() {
        return threads;
    }
}
