import java.util.Objects;
class Checks {
    static int count;
    static void yes(boolean condition) {
        count++;
        if (!condition) throw new AssertionError("check " + count);
    }
    static void eq(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
        count++;
    }
    static void closeTo(float expected, float actual) {
        if (!(Math.abs(expected - actual) < 0.001f)) throw new AssertionError(expected + " != " + actual);
        count++;
    }
    static void done(String name) { System.out.println(name + " OK (" + count + " checks)"); }
}
