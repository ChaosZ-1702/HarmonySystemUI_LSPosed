import java.nio.file.Files;
import java.nio.file.Path;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Effects;

public final class EffectsTest extends Checks {
    public static void main(String[] args) throws Exception {
        var folder = Files.createDirectories(Path.of("work/reports"));
        try (var file = Files.newBufferedWriter(folder.resolve("effects.tsv"))) {
            file.write("kind\tname\tvariant\tvalue\n");
            for (int i=0;i<=100;i++) {
                float t = i/100f;
                float radius=Effects.radius(t), sat=Effects.saturation(t);
                closeTo(45*t,radius);
                closeTo(1+.2f*t,sat);
                file.write("scene\tradius\t"+i+"\t"+radius+"\n");
                file.write("scene\tsaturation\t"+i+"\t"+sat+"\n");
                int step=Effects.step(t,true,false);
                yes(step>=0 && step<=8 && Math.abs(step/8f-t)<=.063f);
                eq(0,Effects.step(t,true,true));
                eq(0,Effects.step(t,false,false));
                yes(Effects.swipe(t)>=0 && Effects.swipe(t)<1.03f);
                yes(Effects.toggle(t)>=0 && Effects.toggle(t)<=1f);
                if(i>0) yes(Effects.toggle(t)>Effects.toggle((i-1)/100f));
            }
            for(float t:new float[]{0, -1, Float.POSITIVE_INFINITY,Float.NaN}) {
                eq(0f,Effects.radius(t));
                eq(0f,Effects.swipe(t));
                eq(0f,Effects.toggle(t));
            }
            eq(45f,Effects.radius(2f));
            eq(1f,Effects.swipe(1f));
            eq(1f,Effects.toggle(1f));
            yes(Effects.swipe(.63f)>1);
            for (int i=0; i<32; i++) {
                eq(32*i,Effects.rowDelay(true,i));
                eq(0,Effects.rowDelay(false,i));
                eq(250+32*i,Effects.span(true,i+1));
                eq(250,Effects.span(false,i+1));
                file.write("row\tshow\t"+i+"\t"+Effects.rowDelay(true,i)+"\n");
                file.write("row\thide\t"+i+"\t"+Effects.rowDelay(false,i)+"\n");
            }
            for (int delay : new int[]{0,1,33,80,200}) {
                for (boolean direct : new boolean[]{false,true}) {
                    int duration=Effects.iconLayoutMs(delay,direct);
                    eq(direct?0:delay==0?100:333,duration);
                    file.write("layout\t"+delay+"\t"+direct+"\t"+duration+"\n");
                }
            }
            file.write("float\tresponse\tall\t"+Effects.ICON_RESPONSE+"\n");
            file.write("float\tdamping\tall\t"+Effects.ICON_DAMPING+"\n");
            file.write("float\ticonScale\tall\t"+Effects.SCALE+"\n");
            eq(0,Effects.span(true,0));
            eq(0,Effects.span(false,0));
            file.write("scale\trow\tall\t"+Effects.ROW_SCALE+"\n");
            for (var k:Controls.Key.values()) {
                for(boolean dark:new boolean[]{false,true}) for (boolean on:new boolean[]{false,true}) {
                    int duration=Effects.feedbackMs(k,on,dark);
                    yes(duration>=200 && duration<=900);
                    file.write("timing\t"+k+"\t"+(dark?"night":"day")+(on?"On":"Off")+"\t"+duration+"\n");
                }
            }
            for(var f:Effects.class.getDeclaredFields()) if(f.getType()==int.class)
                file.write("int\t"+f.getName()+"\tall\t"+Integer.toUnsignedLong(f.getInt(null))+"\n");
        }
        done("P6 material, motion, fallback");
    }
}
