import static io.github.chaosz.harmonysystemui.core.PanelRules.*;
import static io.github.chaosz.harmonysystemui.core.PanelRules.Page.*;

public final class PanelProbe {
    private static void emit(String group, Object... values) {
        StringBuilder line = new StringBuilder(group);
        for (Object value: values) line.append('\t').append(value);
        System.out.println(line);
    }
    public static void main(String[] args) {
        for (int w : new int[]{320,360,414,540,720,800}) for (int hole : new int[]{0,18,48})
            for (boolean portrait : new boolean[]{true,false}) for(boolean pocket:new boolean[]{false,true})
                for (float density : new float[]{1,2,3.5f}) for(int x = 0; x<=w; x+=10) {
                    float b = split(w*density, hole*density, portrait, pocket);
                    emit("split",w,hole,portrait,pocket,density,x,b,start(x*density,b,true));
                }
        float[] axis={-300,-100,-20,-5.01f,-5,-4.99f,-1,0,1,4.99f,5,5.01f,20,100,300};
        for (float x : axis) for (float y : axis) emit("direction",x,y,direction(x,y));
        for (int x=-303;x<=303;x++) for (int ms : new int[]{10,60,100,120,500,1000}) {
            emit("switch",x,ms,switchPage(x,ms),springSpeed(x,ms));
        }
        for (Page origin : new Page[]{NOTICES,CONTROLS}) {
            for (int x=-315;x<=315;x+=3) {
                float travel = travelX(origin,x);
                emit("drag",origin,x,travel,fade(travel),retreat(travel));
                for (float span:new float[]{240,365.71f,800}) {
                    Slide s=slide(origin,x,span);
                    emit("frame",origin,travel,span,s.sourceX(),s.sourceOpacity(),s.sourceScale(),
                            s.incomingX(),s.incomingOpacity(),s.forward());
                }
            }
        }
        for (float y=5;y<=320;y+=.5f) {
            emit("down",y,progress(y),overscroll(y),showsTarget(y));
            for (int speed:new int[]{-1501,-1001,-1000,-251,0,250,251,999,1001}) {
                emit("open",y,speed,topSwitch(y,speed));
            }
        }
        for (float first:new float[]{0,8,90,143,305}) for(float peak:new float[]{25,90,118,150,300})
            for(float drop:new float[]{-12,0,1,4.75f,5,5.25f,12,25}) for(boolean granted:new boolean[]{true,false}) {
                float last=peak-drop;
                emit("desktop",first,peak,last,granted,desktop(granted,Math.max(first,Math.max(peak,last)),last));
            }
        emit("spring",STIFFNESS,DAMPING,FINGER_BEHAVIOR_K,SETTLE_MS,FAST_MS);
    }
}
