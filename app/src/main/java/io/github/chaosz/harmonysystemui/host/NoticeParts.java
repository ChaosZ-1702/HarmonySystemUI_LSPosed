package io.github.chaosz.harmonysystemui.host;

import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.NoticeMetrics;
import io.github.chaosz.harmonysystemui.ui.Ui;
import java.util.ArrayList;
import static io.github.chaosz.harmonysystemui.host.NoticeTemplate.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.is;

/**
 * Measured slots of a system template. Never copy a CharSequence, image, progress value, media
 * token or action. Each slot can be relinquished independently if a later update no longer fits.
 */
final class NoticeParts implements AutoCloseable {
    // IDs from the signed framework-res table, checked by tools/check_companions.py.
    static final int MEDIA_ACTIONS=0x01020462, CHRONOMETER=0x010202cf;
    static final int COLUMN=0x010202e5, EXPAND=0x010204c6;
    static final int HEADER=0x010204c7, APP=0x01020266, TIME=0x0102063d, PERSON=0x01020311;
    static final int CAPTION=0x010203b8, EXTRA=0x010203ba, PICTURE=0x01020294, TIMER=0x010202d0;
    private static final int THREAD=0x010204da, SENDER=0x0102046f, MESSAGES=0x010203ad, MESSAGE=0x01020470;
    private static final int SP=TypedValue.COMPLEX_UNIT_SP, PX=TypedValue.COMPLEX_UNIT_PX;
    private static final String INTERNAL="com.android.internal.widget.";
    private enum Role { TITLE, BODY, TIME, APP }
    private final ArrayList<Slot> slots=new ArrayList<>(6);
    private final View root;
    private final int side;

    NoticeParts(View root) {
        this.root=root;
        side=Ui.dp(root.getContext(),NoticeMetrics.PADDING);
    }

    private static final class Slot {
        final View view;
        final Object owner;
        final String field;
        final int id;
        final Style edits=new Style();
        int lines;
        Slot(View view,Object owner,String field) {
            this.view=view;
            this.owner=owner;
            this.field=field;
            id=view.getId();
        }
    }

    private Slot allow(Object owner,String field,View view,int id) {
        if (view==null || !part(root,view,id) || view.isFocusable() || view.isLayoutRequested()
                || view instanceof EditText || view instanceof SeekBar || slots.size()>=32) return null;
        for (int i=0;i<slots.size();i++) if (slots.get(i).view==view) return null;
        var part=new Slot(view,owner,field);
        slots.add(part);
        return part;
    }

    void bind(Object wrapper,Face face,boolean labels,boolean heads,boolean ongoing,boolean live) {
        if (face==Face.COLLAPSED) {
            // The original icon column already uses 32dp badges. Keep its expand target intact.
            direct(TIME,Role.TIME);
            return;
        }
        if (face==Face.SUMMARY) {
            field(wrapper,"mAppNameText",APP,Role.TITLE);
            field(wrapper,"mHeaderText",CAPTION,Role.BODY);
            field(wrapper,"mTimeView",TIME,Role.TIME);
            return;
        }
        if (labels) {
            field(wrapper,"mTitle",TITLE,Role.TITLE);
            field(wrapper,"mHnTitle",SECOND,Role.TITLE);
            field(wrapper,"mText",BODY,Role.BODY);
            field(wrapper,"mAppNameText",APP,Role.APP);
            field(wrapper,"mTime",TIME,Role.TIME);
            if (face==Face.LONG_TEXT) field(wrapper,"mBigtext",BIG,Role.BODY);
        }
        switch (face) {
            case PHOTO -> {
                if (Names.get(wrapper,"mImageView") instanceof ImageView image) {
                    Slot s=allow(wrapper,"mImageView",image,PICTURE);
                    if (s!=null && !image.getClipToOutline()) Material.add(s.edits,image,NoticeMetrics.RADIUS,true,0,0);
                }
            }
            case MESSAGE -> {
                field(wrapper,"mTitleInHeader",EXTRA,Role.TITLE);
                thread(Names.get(wrapper,"mMessagingLinearLayout"));
            }
            case CONVERSATION -> {
                field(wrapper,"conversationTitleView",PERSON,Role.TITLE);
                thread(Names.get(wrapper,"messagingLinearLayout"));
            }
            case COMPACT_MESSAGE -> {
                field(wrapper,"titleView",TITLE,Role.TITLE);
                field(wrapper,"headerTextSecondary",EXTRA,Role.TITLE);
                field(wrapper,"subText",CAPTION,Role.BODY);
            }
            case CALL -> {
                if (Names.get(wrapper,"callLayout")==root) direct(TIMER,Role.TIME);
            }
            case PLAYER -> {
                // The button strip, transport command dispatch, queue and seek thumb stay with MediaStyle.
                if (Names.get(wrapper,"mActions") instanceof View actions && actions.getId()==MEDIA_ACTIONS) {
                    Slot s=allow(wrapper,"mActions",actions,MEDIA_ACTIONS);
                    if (s!=null && actions.getHeight()>0)
                        Material.add(s.edits,actions,NoticeMetrics.RADIUS,false,0,0x24ffffff);
                }
            }
            default -> { }
        }
        if (face==Face.DOWNLOAD || live || ongoing) {
            progress(wrapper,"mProgressBar",Names.get(wrapper,"mProgressBar"),live);
        }
        if (ongoing && !heads && face!=Face.CALL) direct(CHRONOMETER,Role.TIME);
    }

    // Only called for a verified framework template in the vendor's own Google card container.
    void live(boolean call) {
        direct(TITLE,Role.TITLE);
        direct(SECOND,Role.TITLE);
        direct(BODY,Role.BODY);
        direct(APP,Role.APP);
        direct(TIME,Role.TIME);
        direct(call ? TIMER : CHRONOMETER,Role.TIME);
        progress(null,null,root.findViewById(android.R.id.progress),true);
    }

    private void field(Object w,String field,int id,Role role) {
        if (Names.get(w,field) instanceof TextView t) text(w,field,t,id,role);
    }

    private void direct(int id,Role role) {
        if (root.findViewById(id) instanceof TextView t) text(null,null,t,id,role);
    }

    // H's framework-res messaging_group and messaging_text_message. Ignore custom and image groups.
    private void thread(Object column) {
        if (!(column instanceof ViewGroup list) || !is(list,INTERNAL+"MessagingLinearLayout")
                || !part(root,list,THREAD) || list.getChildCount()>64) return;
        for (int i=list.getChildCount()-1;i>=0 && slots.size()<32;i--) {
            View group=list.getChildAt(i);
            if (!is(group,INTERNAL+"MessagingGroup") || !part(list,group,ROOT)) continue;
            if (group.findViewById(SENDER) instanceof TextView v) text(null,null,v,SENDER,Role.TITLE);
            if (!(group.findViewById(MESSAGES) instanceof ViewGroup messages)
                    || !is(messages,INTERNAL+"MessagingLinearLayout") || messages.getChildCount()>64) continue;
            for (int j=messages.getChildCount()-1;j>=0 && slots.size()<32;j--) {
                if (messages.getChildAt(j) instanceof TextView v && is(v,INTERNAL+"MessagingTextMessage"))
                    text(null,null,v,MESSAGE,Role.BODY);
            }
        }
    }

    private void progress(Object owner,String field,Object value,boolean live) {
        if (!(value instanceof ProgressBar track) || track.isIndeterminate()) return;
        Slot s=allow(owner,field,track,android.R.id.progress);
        if (s==null) return;
        inset(s,Ui.dp(root.getContext(),64));
        // No changes to the track drawable, segments, tint, range or system-driven animation.
        if (track.getHeight()>=Ui.dp(root.getContext(),4))
            Material.add(s.edits,track,NoticeMetrics.RADIUS,false,0,live ? 0x55ffffff : 0x30ffffff);
    }

    /** Use only already vacant horizontal space. Preserve siblings and any larger platform inset. */
    private void inset(Slot s,int needed) {
        View v=s.view;
        if (v.getLayoutParams().width!=ViewGroup.LayoutParams.MATCH_PARENT) return;
        int left=0;
        View cursor=v;
        while (cursor!=root) {
            if (cursor.getTranslationX()!=0 || !(cursor.getParent() instanceof View parent)) return;
            left+=cursor.getLeft()-parent.getScrollX();
            cursor=parent;
        }
        int a=Math.max(v.getPaddingLeft(),side-left);
        int b=Math.max(v.getPaddingRight(),side-(root.getWidth()-left-v.getWidth()));
        if (a+b+needed>v.getWidth() || a>side || b>side) return;
        boolean rtl=v.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
        s.edits.padding(v,rtl?b:a,v.getPaddingTop(),rtl?a:b,v.getPaddingBottom());
    }

    private static boolean complete(Layout layout,int bound) {
        if (layout==null || layout.getLineCount()<1 || layout.getLineCount()>bound) return false;
        for (int i=0;i<layout.getLineCount();i++) if (layout.getEllipsisCount(i)>0) return false;
        return true;
    }

    private void text(Object owner,String field,TextView v,int id,Role role) {
        if (v.isTextSelectable() || v.getAutoSizeTextType()!=TextView.AUTO_SIZE_TEXT_TYPE_NONE
                || v.getKeyListener()!=null || v.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod) return;
        int max=role==Role.BODY ? NoticeMetrics.MAX_LINES : 1;
        Layout layout=v.getLayout();
        if (!complete(layout,max)) return;
        Slot s=allow(owner,field,v,id);
        if (s==null) return;
        s.lines=layout.getLineCount();
        var metrics=v.getResources().getDisplayMetrics();
        float scale=v.getResources().getConfiguration().fontScale;
        float old=v.getTextSize();
        if (!Float.isFinite(old) || old<=0 || scale<.5f || scale>1.15f) return;
        boolean time=role==Role.TIME;
        int sp=time||role==Role.APP ? NoticeMetrics.TIME : NoticeMetrics.TEXT;
        float target=TypedValue.applyDimension(SP,sp,metrics);
        float host=TypedValue.applyDimension(SP,NoticeMetrics.HOST_TEXT,metrics);
        // Both sizes are confirmed in this framework-res. Never shrink an enlarged title or timer.
        float small=TypedValue.applyDimension(SP,NoticeMetrics.TIME,metrics);
        if (old>=target || !NoticeMetrics.canGrow(old,host,target,scale)
                && !NoticeMetrics.canGrow(old,small,target,scale)) target=old;
        float used=0;
        for (int i=0;i<s.lines;i++) used=Math.max(used,layout.getLineWidth(i));
        int space=v.getWidth()-v.getCompoundPaddingLeft()-v.getCompoundPaddingRight();
        if (!NoticeMetrics.space(used,space,old,target)) target=old;
        int needed=(int)Math.ceil(used*(target/old))+2;
        if (!time && role!=Role.APP) inset(s,needed);
        if (v.getTypeface()==null || !v.getTypeface().isBold()) {
            int weight=role==Role.TITLE ? NoticeMetrics.TITLE_WEIGHT : NoticeMetrics.BODY_WEIGHT;
            if (time || v.getTypeface()==null || v.getTypeface().getWeight()!=weight)
                s.edits.font(v,weight,time);
        }
        if (target>old && v.getLayoutParams().height==ViewGroup.LayoutParams.WRAP_CONTENT) {
            int unit=v.getTextSizeUnit();
            float restore=unit==SP && android.os.Build.VERSION.SDK_INT>=34
                    ? TypedValue.deriveDimension(SP,old,metrics) : old;
            if (unit==PX || unit==SP && TypedValue.applyDimension(SP,restore,metrics)==old) {
                float applied=target;
                s.edits.restore(() -> {
                    if (v.getTextSizeUnit()==SP && v.getTextSize()==applied) v.setTextSize(unit,restore);
                });
                v.setTextSize(SP,sp);
            }
        }
        if (s.lines>1 && v.getLineSpacingExtra()==0 && v.getLineSpacingMultiplier()==1) {
            float extra=Math.round(TypedValue.applyDimension(SP,NoticeMetrics.LINE,metrics))-v.getLineHeight();
            if (extra>0 && extra<old*.5f) {
                s.edits.restore(() -> {
                    if (v.getLineSpacingExtra()==extra && v.getLineSpacingMultiplier()==1) v.setLineSpacing(0,1);
                });
                v.setLineSpacing(extra,1);
            }
        }
    }

    private boolean fits(Slot s) {
        View v=s.view;
        if (s.owner!=null && Names.get(s.owner,s.field)!=v || !part(root,v,s.id) || v.isFocusable()) return false;
        if (v.isLayoutRequested() || root.isLayoutRequested()) return true;
        if (v instanceof TextView t) {
            Layout next=t.getLayout();
            if (t.isTextSelectable() || !complete(next,s.lines)
                    || next.getHeight()>t.getHeight()-t.getCompoundPaddingTop()-t.getCompoundPaddingBottom()) return false;
        }
        if (v instanceof ProgressBar p && p.isIndeterminate()) return false;
        while (v!=root) {
            if (!(v.getParent() instanceof View parent) || v.getTop()<0 || v.getBottom()>parent.getHeight()
                    || v.getLeft()<0 || v.getRight()>parent.getWidth()) return false;
            v=parent;
        }
        return true;
    }

    void verify() {
        for (int i=slots.size()-1;i>=0;i--) if (!fits(slots.get(i))) slots.remove(i).edits.close();
    }

    @Override public void close() {
        try { for (int i=slots.size()-1;i>=0;i--) slots.get(i).edits.close(); }
        finally { slots.clear(); }
    }
}
