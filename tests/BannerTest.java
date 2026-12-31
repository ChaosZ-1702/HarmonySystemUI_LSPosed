import io.github.chaosz.harmonysystemui.core.BannerRules;
import io.github.chaosz.harmonysystemui.core.StatusRules;
import io.github.chaosz.harmonysystemui.core.Samples;
import static io.github.chaosz.harmonysystemui.core.StatusRules.*;

public final class BannerTest {
    private static int checks;
    private static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        checks++;
    }

    public static void main(String[] args) {
        for (int i=-25; i<=1025; i++) {
            float t=i*.001f;
            float size=BannerRules.morph(t), returnY=BannerRules.rebound(t);
            expect(size>=0 && size<1.04f && returnY>=0 && returnY<1.03f,"bounded spring");
            if (t<=0 || t>=1) expect(size==(t<=0 ? 0 : 1) && size==returnY,"endpoints");
        }
        expect(!BannerRules.hide(-40,false) && BannerRules.hide(-40.1f,false),"phone threshold");
        expect(!BannerRules.hide(-10,true) && BannerRules.hide(-10.1f,true),"immersive threshold");
        expect(!BannerRules.foldLive(-25) && BannerRules.foldLive(-25.1f),"separate live threshold");
        for(float unknown : new float[]{Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY}) {
            expect(!BannerRules.hide(unknown,true) && !BannerRules.foldLive(unknown)
                    && BannerRules.dragLive(unknown,0)==0 && BannerRules.dragLive(0,unknown)==0,"unknown motion");
        }

        for(int i=0; i<1280; i++) for(int w : new int[]{1,49,75,96}) {
            boolean outside=Capsule.outside(i,w,530,750);
            expect(outside==(i+w<=530 || i>=750),"clear pixels");
        }
        for(boolean rtl:new boolean[]{false,true}) for(float d:new float[]{1.25f,2.625f,3.5f})
        for(float half:new float[]{0,6,10,12,16,20}) {
            float width=360,middle=width/2;
            Content c=Samples.CAPSULE.status(42,0);
            Frame f=new Frame(width,38,d,0,0,middle-half,middle+half,rtl,false,false);
            Plan result=StatusRules.layout(f,c);
            Box b=result.first(Slot.CAPSULE);
            expect(b!=null && b.visible() && b.h()==28 && b.w()==58,"visible live slot");
            float gap=rtl ? result.first(Slot.CLOCK).x()-b.end() : b.x()-result.first(Slot.CLOCK).end();
            if (half==0) expect(gap==8,"free-standing base and state spacing");
            else {
                float at=rtl ? b.x()-middle : middle-b.end();
                expect(at==Math.max(half,14)+4,"reserve sensor before aligning TOP item");
                for(Box other:result.boxes()) if(other!=b && other.visible())
                    expect(other.end()<=b.x()-4 || other.x()>=b.end()+4,"clear capsule spacing");
            }
        }
        System.out.println("Banner and capsule rules OK ("+checks+" checks)");
    }
}
