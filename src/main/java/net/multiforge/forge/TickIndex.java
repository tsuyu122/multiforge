package net.multiforge.forge;

import net.minecraft.world.NextTickListEntry;
import net.multiforge.core.ColumnTreeSet;
import org.apache.logging.log4j.LogManager;

/**
 * The parts of TickIndexMixin that call JDK methods or build lambdas: the 1.16.5 mixin library cannot
 * inspect JDK classes on Java 21, so they cannot live in the mixin.
 */
public final class TickIndex {

    private TickIndex() {
    }

    public static <T> ColumnTreeSet<NextTickListEntry<T>> create() {
        return new ColumnTreeSet<NextTickListEntry<T>>(NextTickListEntry.func_223192_a(),
            entry -> entry.field_180282_a.func_177958_n(), entry -> entry.field_180282_a.func_177952_p());
    }

    public static void mismatch() {
        LogManager.getLogger("MultiForge").error("Tick index mismatch");
    }
}
