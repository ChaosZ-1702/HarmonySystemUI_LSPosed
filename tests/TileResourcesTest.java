import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.TileResources;
import java.util.HashSet;
import java.util.Set;

/** Matrix of allowed endpoint pairs and a tabular probe for tools/tile_replay.py. */
public final class TileResourcesTest {
    private static int checks;

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("Tile resource branch " + checks);
    }

    public static void main(String[] args) {
        boolean probe = args.length==1 && args[0].equals("--probe");
        Set<TileResources> variants = new HashSet<>();
        Set<String> icons = new HashSet<>();
        Set<String> animations = new HashSet<>();
        check(TileResources.forState(null,true)==null && TileResources.forState(null,false)==null);
        for (Key key : Key.values()) for (int i = 0; i < 2; i++) {
            var expected = TileResources.forState(key,i==1);
            if (expected == null) continue;
            check(variants.add(expected));
            check(icons.add(expected.still()));
            check(!expected.still().endsWith("_disable") && !expected.still().endsWith("_process"));
            if (expected.motion()!=null) check(animations.add(expected.motion()));
            if (probe) System.out.println(key + "\t" + (i==1 ? "ACTIVE" : "INACTIVE") + "\t"
                    + expected.still() + "\t" + (expected.motion()==null ? "-" : expected.motion()));
        }
        check(variants.size()==30 && animations.size()==26);
        for (var variant : variants) {
            check(!variant.accepts(null,null) && !variant.accepts("",null));
            for (String icon : icons) {
                check(variant.accepts(icon,null)==icon.equals(variant.still()));
                check(!variant.accepts(icon,""));
                for (String animation : animations) {
                    check(variant.accepts(icon,animation)
                            ==(icon.equals(variant.still()) && animation.equals(variant.motion())));
                }
            }
        }
        if (!probe) System.out.println("TileResourcesTest: " + checks + " pairing checks");
    }
}
