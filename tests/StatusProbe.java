import io.github.chaosz.harmonysystemui.core.HostIcons;
import static io.github.chaosz.harmonysystemui.core.StatusRules.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Tab-separated results consumed by tools/status_replay.py. Reads only public resource names. */
public final class StatusProbe {
    static void row(Object... values) {
        for (int i=0;i<values.length;i++) {
            if (i!=0) System.out.print('\t');
            System.out.print(values[i]);
        }
        System.out.println();
    }
    public static void main(String[] args) throws Exception {
        for(int percent=0;percent<=100;percent++)
        for(Charge charge:Charge.values()) for(boolean wireless:new boolean[]{false,true})
        for(boolean save:new boolean[]{false,true}){
            if (charge==Charge.NONE && wireless) continue;
            Battery b=new Battery(percent,charge,save,Label.OFF,wireless);
            row("power",percent,charge,wireless,save,b.step(),Integer.toHexString(b.paint(0xff223344)),
                    b.badge(),b.sideBadge());
        }
        for(int gen:new int[]{0,6,7}) for(boolean plus:new boolean[]{false,true})
        for(boolean metered:new boolean[]{false,true}) for(int level=0;level<5;level++)
        for(Flow flow:new Flow[]{Flow.IDLE,Flow.IN,Flow.OUT,Flow.BOTH}){
            if ((gen==0 && plus) || (gen!=0 && metered)) continue;
            Wifi w=new Wifi(level,gen,plus,flow,false,metered);
            row("wifi",level,gen,plus,metered,flow,w.layerMask(),flow.layerMask(),w.categoryBadge());
        }
        var reader=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII));
        for(String name;(name=reader.readLine())!=null;){
            Radio r=HostIcons.radio(name);
            int bars=HostIcons.bars(name);
            Wifi wifi=HostIcons.wifi(name);
            Flow flow=HostIcons.flow(name);
            Accessory device=HostIcons.accessory(name);
            Mark mark=HostIcons.mark(name);
            if(r!=Radio.UNKNOWN) row("drawable",name,"radio",r);
            if(bars>=0) row("drawable",name,"cell",bars);
            if(wifi!=null) row("drawable",name,"wifi",wifi);
            if(flow!=Flow.NONE) row("drawable",name,"traffic",flow);
            if(device!=null) row("drawable",name,device.headset() ? "earphone" : "bluetooth",device.level());
            if(mark!=null) row("drawable",name,"system",mark);
        }
    }
}
