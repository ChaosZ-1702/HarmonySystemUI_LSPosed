import io.github.chaosz.harmonysystemui.core.SliderRules;

public final class SliderTest {
    private static int checks;
    private static void yes(boolean b) { checks++; if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        for (var light : new boolean[]{false,true}) for (var x : new boolean[]{false,true})
            for (var rtl : new boolean[]{false,true}) for (int min : new int[]{0,1,4}) {
                int max=light?255:15;
                var slider=new SliderRules(light,min,max,128,x,rtl,0);
                yes(slider.value(-5)==min && slider.value(135)==max);
                yes(slider.fill(-1)==0 && slider.fill(max+1)==128);
                yes(slider.tap(0,0)==(x&&!rtl?0:128));
                yes(slider.tap(128,128)==(x&&!rtl?128:0));
                yes(slider.advance(64,13,8)==(x?(rtl?51:77):56));
                yes(slider.pan(-0.01)==0 && slider.pan(128.1)==128);
                int previous=min;
                for(int i=0;i<=640;i++) {
                    int now=slider.value(i*.2);
                    yes(now>=previous && now<=max);
                    previous=now;
                }
                for (int i=min;i<=max;i++) yes(slider.value(slider.fill(i))==i);
            }
        var volume=new SliderRules(false,0,15,128,true,false,128d/15);
        yes(volume.value(0.0001)==1 && volume.value(12)==2);
        yes(volume.pan(-50)==volume.minimumFill());
        yes(volume.pan(volume.advance(volume.advance(5,-21,0),22,0))==volume.minimumFill());
        var light=new SliderRules(true,0,255,128,true,false,0);
        yes(light.value(64)==73);
        yes(light.percent(64)==50);
        for (double n : new double[]{-1,0,Double.NaN,Double.POSITIVE_INFINITY}) {
            try { new SliderRules(true,1,255,n,true,false,0); throw new AssertionError(); }
            catch(IllegalArgumentException expected) { checks++; }
        }
        System.out.println("Slider rules OK ("+checks+" checks)");
    }
}
