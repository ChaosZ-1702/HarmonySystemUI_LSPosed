import io.github.chaosz.harmonysystemui.core.SliderRules;

/** A compact stream of actual Java results. ABC tests recompute every output column. */
public final class SliderProbe {
    public static void main(String[] args) {
        StringBuilder out=new StringBuilder(512000);
        for (int mask=0;mask<16;mask++) {
            boolean bright=(mask&1)!=0, horizontal=(mask&2)!=0, rtl=(mask&4)!=0, low=(mask&8)!=0;
            for (double extent : new double[]{116,128,272}) {
                int min=low ? (bright?4:1) : 0;
                int max=bright?255:15;
                double minimum=!bright && low ? extent/15 : 0;
                SliderRules s=new SliderRules(bright,min,max,extent,horizontal,rtl,minimum);
                for (int i=0;i<=128;i++) {
                    double ui=i*extent/128;
                    int value=min+(max-min)*i/128;
                    double x=ui, y=ui*.8;
                    double dx=(i%11-5)*17.25, dy=(i%9-4)*13.75;
                    double end=s.advance(ui,dx,dy);
                    out.append(mask).append(' ').append(extent).append(' ').append(min).append(' ').append(max)
                        .append(' ').append(value).append(' ').append(ui).append(' ').append(x).append(' ').append(y)
                        .append(' ').append(dx).append(' ').append(dy).append(' ').append(s.fill(value))
                        .append(' ').append(s.value(ui)).append(' ').append(end).append(' ').append(s.pan(end))
                        .append(' ').append(s.tap(x,y)).append('\n');
                }
            }
        }
        System.out.print(out);
    }
}
