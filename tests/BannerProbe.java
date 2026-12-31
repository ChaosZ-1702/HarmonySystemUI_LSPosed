import io.github.chaosz.harmonysystemui.core.BannerRules;

public final class BannerProbe {
    public static void main(String[] args) {
        System.out.println(BannerRules.LIVE_MS+" "+BannerRules.MORPH_MS+" "+BannerRules.Y_DELAY_MS+" "+
                BannerRules.REPLACE_MS+" "+BannerRules.SPRING_K+" "+BannerRules.SPRING_C+" "+
                BannerRules.REBOUND_K+" "+BannerRules.REBOUND_C);
        for(int bits=0; bits<4; bits++) for(int speed:new int[]{0,220,300,301,850})
            for(float dy:new float[]{-90,-40.25f,-40,-39.75f,-25.25f,-25,-24.75f,-10.25f,-10,-9.75f,-1,0,1,10,40,160}) {
                System.out.println(bits+" "+speed+" "+dy+" "+BannerRules.radius((bits&1)!=0)+" "+
                        (BannerRules.hide(dy,(bits&2)!=0)?1:0)+" "+(BannerRules.foldLive(dy)?1:0)+" "+
                        BannerRules.dragLive(dy,speed));
            }
    }
}
