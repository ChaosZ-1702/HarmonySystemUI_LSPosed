import io.github.chaosz.harmonysystemui.core.ClockRules;

public final class ClockTest {
    private static int checks;

    private static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("clock scenario " + checks);
    }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("probe")) {
            System.out.printf("%d %d %d %d %d %d%n", ClockRules.HOLD_MS, ClockRules.MOVEMENT,
                    ClockRules.DURATION_MS, ClockRules.WEIGHT, ClockRules.SIZE, ClockRules.CARRIER_SIZE);
            return;
        }
        ClockRules clock = new ClockRules();
        check(!clock.waiting() && !clock.fire(5000) && !clock.move(3,0,0));
        for (float d : new float[]{.75f,1,1.5f,2,2.75f,3,3.5f,4,4.5f}) {
            for (int direction : new int[]{-1,1}) {
                for (int length = 0; length < 24; length++) {
                    for (int hold = 744; hold <= 756; hold++) {
                        check(clock.begin(1000,44,55,d));
                        check(clock.due() == 1750);
                        check(clock.move(1000,44+direction*length*d,55)==(length<=10));
                        check(clock.move(1000,44,55)==(length<=10));
                        check(clock.fire(1000+hold)==(length<=10 && hold>=750));
                        check(clock.fire(3000)==(length<=10 && hold<750));
                        check(!clock.fire(4000));
                    }
                }
            }
            check(clock.begin(1000,0,0,d) && clock.move(1000,6*d,8*d));
            check(!clock.move(1000,8*d,8*d) && !clock.fire(2000));
            check(clock.begin(1555,40,60,d) && !clock.move(2,40,60));
            check(clock.begin(1200,0,0,d) && !clock.move(1200,Float.NaN,0));
            check(clock.begin(1111,0,0,d));
            clock.cancel();
            check(!clock.waiting() && !clock.fire(2000));
        }
        check(!clock.begin(-1,0,0,2));
        check(!clock.begin(1,0,0,0));
        check(!clock.begin(1,0,0,Float.POSITIVE_INFINITY));
        check(!clock.begin(1,Float.NaN,0,1));
        for (long wall : new long[]{-550,-1,0,1,1700000000123L,1700000000999L,1700000001000L}) {
            long elapsed = 0;
            int ticks = 0;
            while (elapsed < 900000) {
                long wait = ClockRules.delay(elapsed,wall+elapsed);
                check(wait > 0 && wait <= 1000 && elapsed+wait <= 900000);
                elapsed += wait;
                check(elapsed==900000 || Math.floorMod(wall+elapsed,1000)==0);
                ticks++;
            }
            check(ticks==900 || ticks==901);
            check(ClockRules.delay(elapsed,wall+elapsed)==0);
            check(ClockRules.delay(-1,wall)==0);
            check(ClockRules.delay(elapsed+86400000,wall)==0);
        }
        System.out.println("Clock timing and cancellation OK " + checks);
    }
}
