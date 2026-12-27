package net.multiforge.neoforge.zone;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.multiforge.core.scheduler.ZoneGuard;

/**
 * The level's random source throws when two threads use it. Outside a zone worker this is the
 * original source, so vanilla behaviour is unchanged; each worker gets one of its own.
 */
public final class ZoneRandom implements RandomSource {

    private final RandomSource server;
    private final ThreadLocal<RandomSource> worker = ThreadLocal.withInitial(RandomSource::create);

    public ZoneRandom(RandomSource server) {
        this.server = server;
    }

    private RandomSource current() {
        return ZoneGuard.inZone() ? worker.get() : server;
    }

    @Override
    public RandomSource fork() {
        return current().fork();
    }

    @Override
    public PositionalRandomFactory forkPositional() {
        return current().forkPositional();
    }

    @Override
    public void setSeed(long seed) {
        current().setSeed(seed);
    }

    @Override
    public int nextInt() {
        return current().nextInt();
    }

    @Override
    public int nextInt(int bound) {
        return current().nextInt(bound);
    }

    @Override
    public long nextLong() {
        return current().nextLong();
    }

    @Override
    public boolean nextBoolean() {
        return current().nextBoolean();
    }

    @Override
    public float nextFloat() {
        return current().nextFloat();
    }

    @Override
    public double nextDouble() {
        return current().nextDouble();
    }

    @Override
    public double nextGaussian() {
        return current().nextGaussian();
    }
}
