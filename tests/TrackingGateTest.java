import net.multiforge.core.TrackingGate;

/** When the movement gate lets a full tracking pass through. */
public final class TrackingGateTest {

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    public static void main(String[] args) {
        TrackingGate gate = new TrackingGate();
        Object player = new Object();
        check(gate.due(player, 1, 64, 1, 4), "first packet");
        check(!gate.due(player, 2, 64, 1, 4), "a small step");
        check(gate.due(player, 6, 64, 1, 4), "four blocks away");
        check(!gate.due(player, 6, 64, 1, 4), "standing still");
        check(gate.due(player, 6, 64, 17, 4), "another chunk");
        check(gate.due(new Object(), 6, 64, 17, 4), "another player");
        int passes = 0;
        for (int i = 0; i < 100; i++) {
            passes += gate.due(player, 6, 64, 17, 4) ? 1 : 0;
        }
        check(passes == 5, "a full pass every 20 packets, got " + passes);
        check(gate.due(player, 6, 64, 17, 0) && gate.due(player, 6, 64, 17, 0), "step 0 is vanilla");
        System.out.println("TrackingGateTest OK");
    }
}
