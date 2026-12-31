import io.github.chaosz.harmonysystemui.core.MediaRules;

/** Compare every combination of media card permissions with verified ABC branches. */
public final class MediaProbe {
    private static boolean has(int input, int bit) { return (input & (1 << bit)) != 0; }
    public static void main(String[] args) {
        for (int i=0;i<256;i++) {
            var flags=new MediaRules(has(i,0),has(i,1),has(i,2),has(i,3),
                    has(i,4),has(i,5),has(i,6),has(i,7));
            System.out.println(i+" "+flags.showPlayButton()+" "+flags.showPauseIcon()
                    +" "+flags.command(-1)+" "+flags.command(0)+" "+flags.command(1));
        }
    }
}
