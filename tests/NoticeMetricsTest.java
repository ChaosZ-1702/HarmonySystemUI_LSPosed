import java.nio.file.Files;
import java.nio.file.Path;
import static io.github.chaosz.harmonysystemui.core.NoticeMetrics.*;

public final class NoticeMetricsTest {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("metrics " + checks);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        for(int density=120;density<=800;density+=10) {
            float old=density*HOST_TEXT/160f, target=density*TEXT/160f;
            check(canGrow(Math.round(old),old,target,1));
            check(!canGrow(old,old,target,1.5f));
            check(!canGrow(target,old,target,1));
            check(!canGrow(old+1,old,target,1));
            for (int w=0;w<=2048;w+=8) {
                float max=Math.max(0,w-1)*old/target;
                check(!space(max+1,w,old,target));
                if (max>2) check(space(max-1,w,old,target));
            }
        }
        for (float invalid : new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY}) {
            check(!canGrow(13,13,14,invalid));
            check(!canGrow(invalid,13,14,1));
            check(!canGrow(13,13,invalid,1));
            check(!space(invalid,400,13,14));
            check(!space(50,200,invalid,14));
            check(!space(50,200,13,invalid));
        }
        var dir=Files.createDirectories(Path.of("work/reports"));
        Files.writeString(dir.resolve("notice-metrics.tsv"),"title\tbody\tline\ttime\ttitle_weight\tbody_weight\tmax_lines\tapp\tthumbnail\tradius\tpadding\n"
                + TEXT+"\t"+TEXT+"\t"+LINE+"\t"+TIME+"\t"+TITLE_WEIGHT+"\t"+BODY_WEIGHT
                +"\t"+MAX_LINES+"\t"+APP+"\t"+THUMB+"\t"+RADIUS+"\t"+PADDING+"\n");
        System.out.println("Notification sizing: "+checks+" checks");
    }
}
