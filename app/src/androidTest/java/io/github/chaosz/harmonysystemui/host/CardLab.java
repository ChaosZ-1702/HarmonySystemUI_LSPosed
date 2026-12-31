package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import com.android.systemui.controllercenter.views.TileGridItemContainer;
import io.github.chaosz.harmonysystemui.core.Controls;
import java.util.ArrayList;
import java.util.List;

/** Actual Android child layout and dispatch on a synthetic 4-column host including two sliders. */
final class CardLab {
    private final Activity activity;
    private final LabRunner lab;
    private final ArrayList<Node> nodes = new ArrayList<>();
    private record Node(TileGridItemContainer gridItemContainer,int row,int col) {}
    private record Placement(int maxColumns,List<Node> tiles) {}
    private GridLab.Container grid;
    private GridBinding binding;
    private TileGridItemContainer media, wifi, bt, brightness, volume;
    private SeekBar light;
    private int starts, stops;
    private boolean rtl;

    CardLab(Activity a,LabRunner runner) { activity=a; lab=runner; }

    private TileGridItemContainer card(String spec,int row,int col,int rows,int cols) {
        // Deliberately stale accessibility coordinates. Only the actual layout nodes are current.
        var item=new TileGridItemContainer(activity,spec,0,0);
        item.span=new TileGridItemContainer.Span(cols,rows);
        int width=230*cols-30, height=260*rows-40;
        var lp=new FrameLayout.LayoutParams(width,height,Gravity.TOP|Gravity.LEFT);
        lp.topMargin=row*260;
        lp.leftMargin=rtl?890-col*230-width:col*230;
        grid.addView(item,lp);
        if(spec.startsWith("hncard(")){
            item.removeAllViews();
            item.tileView=null;
            item.setOnClickListener(v -> item.clicked++);
        }
        nodes.add(new Node(item,row,col));
        return item;
    }

    private void mount(boolean reverse) {
        rtl=reverse;
        grid=new GridLab.Container(activity);
        grid.dragLineIndicatorPosition=4;
        grid.dragLineDisplayLines=4;
        grid.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        nodes.clear();
        wifi=card("wifi",0,0,1,2);
        bt=card("bt",0,2,1,2);
        media=card("hncard(media)",1,0,2,2);
        brightness=card("hncard(brightness)",1,2,2,1);
        volume=card("hncard(volume)",1,3,2,1);
        card("hncard(superdevice)",3,0,1,4);
        light=new SeekBar(activity);
        light.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s) { starts++; }
            public void onStopTrackingTouch(SeekBar s) { stops++; }
            public void onProgressChanged(SeekBar s,int p,boolean fromUser) {}
        });
        brightness.addView(light,-1,-1);
        grid.gridTilesResult=new Placement(4,nodes);
        FrameLayout holder=new FrameLayout(activity);
        holder.addView(grid,890,1000);
        activity.setContentView(holder);
        binding=new GridBinding(grid,Controls.DEFAULT);
    }

    private void dispatch(int action,float x,float y,long time) {
        MotionEvent e=MotionEvent.obtain(time,time+(action==MotionEvent.ACTION_DOWN ? 0 : action==MotionEvent.ACTION_MOVE ? 16 : 32),action,x,y,0);
        try { grid.dispatchTouchEvent(e); } finally { e.recycle(); }
    }

    void run() {
        for(boolean reverse:new boolean[]{false,true}){
            lab.ui(() -> mount(reverse));
            lab.frames();
            lab.ui(binding::update);
            lab.frames();
            lab.ui(() -> {
                binding.update();
                lab.check(media.getTop()==0 && media.getLeft()==(rtl?460:0),"2x2 media moved first");
                lab.check(wifi.getTop()!=0 || wifi.getLeft()!=media.getLeft(),"other controls vacate target");
                long t=SystemClock.uptimeMillis();
                dispatch(MotionEvent.ACTION_DOWN,media.getLeft()+50,60,t);
                dispatch(MotionEvent.ACTION_UP,media.getLeft()+50,60,t);
            });
            lab.frames();
            lab.ui(() -> {
                lab.check(media.clicked==1 && wifi.clicked==0 && bt.clicked==0,"native media owner only");
                int x=brightness.getLeft(), y=brightness.getTop();
                int old=starts;
                long t=SystemClock.uptimeMillis();
                binding.pointer(true);
                dispatch(MotionEvent.ACTION_DOWN,x+48,y+190,t);
                for (Node node : nodes) {
                    var v=node.gridItemContainer;
                    int left=rtl ? 890-node.col*230-v.getWidth() : node.col*230;
                    int top=node.row*260;
                    v.layout(left,top,left+v.getWidth(),top+v.getHeight());
                }
                lab.check(media.getTop()==260,"host laid out tiles while tracking");
                binding.update();
                lab.check(media.getTop()==0 && brightness.getLeft()==x && brightness.getTop()==y,
                        "seek coordinates survive host layout");
                dispatch(MotionEvent.ACTION_MOVE,x+88,y+190,t);
                dispatch(MotionEvent.ACTION_UP,x+100,y+190,t);
                binding.pointer(false);
                lab.check(starts==old+1 && starts==stops && light.getProgress()>0,"slider "+rtl+" start="+starts+" stop="+stops+" level="+light.getProgress());
                lab.check(volume.clicked==0,"adjacent tile not clicked");
                grid.dragLineDisplayLines=1;
                binding.update();
                lab.check(media.getTop()>=260 && wifi.getTop()==0 && bt.getTop()==0,"no crossing the fold");
                grid.dragLineDisplayLines=4;
                binding.update();
                lab.check(media.getTop()==0,"reclaim full area");
                grid.isEditMode=true;
                binding.update();
                for(Node node:nodes){
                    var v=node.gridItemContainer;
                    lab.check(v.getTop()==node.row*260 && v.getLeft()==(rtl?890-node.col*230-v.getWidth():node.col*230)
                            && v.gridRow==0 && v.gridCol==0,"native positions and edit model restored");
                }
                binding.close();
            });
        }
    }
}
