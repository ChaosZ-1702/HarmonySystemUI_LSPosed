import io.github.chaosz.harmonysystemui.core.StatusRules.Capsule;

/** No device data. Compare phone measurements and the drop-down exception in capsule_replay.py. */
public final class CapsuleProbe {
    public static void main(String[] args) {
        System.out.println("style " + Capsule.HEIGHT + " " + Capsule.RADIUS + " " + Capsule.TEXT + " " + Capsule.MIN_TEXT);
        for (boolean middle : new boolean[]{false,true}) for (boolean before : new boolean[]{false,true})
            for (int holes : new int[]{1,2,3})
                System.out.println("gap " + (middle?1:0) + " " + (before?1:0) + " " + holes + " " + Capsule.gap(middle,before));
        for (int radius : new int[]{4,6,8,9,10,11,12,14})
            System.out.println("circle " + radius + " " + Capsule.circlePadding(radius));
        for (int bits=0;bits<32;bits++) for(int offset=-24;offset<=24;offset++) {
            float edge=163.25f, icon=edge+offset*.25f;
            boolean result=Capsule.overlap(icon,edge,(bits&1)!=0,(bits&2)!=0,(bits&4)!=0,
                    (bits&8)!=0,(bits&16)!=0);
            System.out.println("overlap "+bits+" "+edge+" "+icon+" "+(result?1:0));
        }
        for (int bits=0;bits<4;bits++) for (int width : new int[]{240,320,360,412,550})
            for (int padding : new int[]{12,26,42}) for (int battery : new int[]{0,28,40})
                for (float density : new float[]{1,1.25f,2.625f,3.5f,4.25f}) {
                    float hole = width/2f + 10;
                    float limit=Capsule.rightLimit(width,padding,battery,density,(bits&1)!=0,hole,(bits&2)!=0);
                    System.out.println("limit "+bits+" "+width+" "+padding+" "+battery+" "+density+" "+hole+" "+(double)limit);
                }
    }
}
