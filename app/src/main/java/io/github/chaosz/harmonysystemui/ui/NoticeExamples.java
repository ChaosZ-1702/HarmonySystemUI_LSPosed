package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import io.github.chaosz.harmonysystemui.core.NoticeReplay;
import static io.github.chaosz.harmonysystemui.core.Notices.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** All example copy is generated locally, and only after the exposure decision. */
final class NoticeExamples {
    private NoticeExamples() {}
    enum Scene { DAILY, ACTIVE, PRIVACY, ONE, EMPTY, GROUP23, GROUP24, GROUP25 }

    static String label(Context c, Scene scene) {
        return switch (scene) {
            case DAILY -> tr(c,"消息、照片与分组","Messages, photos and groups");
            case ACTIVE -> tr(c,"来电、媒体与进度","Calls, media and progress");
            case PRIVACY -> tr(c,"锁屏、应用锁与工作资料","Lock screen, app and work locks");
            case ONE -> tr(c,"单条通知","One notification");
            case EMPTY -> tr(c,"空列表","Empty list");
            case GROUP23, GROUP24, GROUP25 -> tr(c,"同一组 · ","One group · ")
                    +(23+scene.ordinal()-Scene.GROUP23.ordinal());
        };
    }

    static void load(NoticeReplay model, Scene scene) {
        model.reset();
        switch (scene) {
            case DAILY -> {
                add(model,1,Kind.MESSAGE);
                add(model,2,Kind.IMAGE);
                for (int i=0;i<4;i++) add(model,100+i,Kind.NORMAL);
                add(model,7,Kind.LONG);
                add(model,9,Kind.CUSTOM);
            }
            case ACTIVE -> {
                add(model,10,Kind.CALL);
                add(model,11,Kind.LIVE);
                add(model,12,Kind.MEDIA);
                add(model,13,Kind.PROGRESS);
                add(model,14,Kind.ONGOING);
            }
            case PRIVACY -> {
                add(model,20,Kind.NORMAL);
                add(model,21,Kind.MESSAGE);
                add(model,22,Kind.LONG);
                add(model,23,Kind.PROGRESS);
                add(model,24,Kind.IMAGE);
            }
            case ONE -> add(model,1,Kind.MESSAGE);
            case EMPTY -> { }
            case GROUP23, GROUP24, GROUP25 -> {
                int count=23+scene.ordinal()-Scene.GROUP23.ordinal();
                for(int i=0;i<count;i++) add(model,100+i,Kind.NORMAL);
            }
        }
    }

    static Item update(Item n) {
        return new Item(n.id(),n.revision()+1,n.app(),n.channel(),n.group(),n.rank(),
                n.time()+1000,n.kind(),n.category(),n.live(),n.visibility(),n.filtered(),
                n.profileLocked(),n.appLocked(),n.ongoing(),n.clearable(),n.reply());
    }

    private static void add(NoticeReplay model,int index,Kind kind) {
        boolean group = index>=100;
        int app = group ? 100 : index;
        Category category = switch (kind) {
            case LIVE, CALL -> Category.LIVE;
            case CUSTOM -> Category.OTHER;
            case MESSAGE -> Category.NEW_PRIORITY;
            default -> Category.NORMAL;
        };
        boolean ongoing = switch (kind) {
            case CALL, LIVE, ONGOING, PROGRESS -> true;
            default -> false;
        };
        Visibility visibility = index==24 ? Visibility.SECRET : index==20 ? Visibility.PUBLIC : Visibility.PRIVATE;
        model.update(new Item(new Id(model.user(),index),1,app,app+200,group?1:0,index,200-index,
                kind,category,kind==Kind.CALL?Live.CALL:Live.DEFAULT,visibility,
                false,index==23,index==22,ongoing,!ongoing,kind==Kind.MESSAGE));
    }

    static String origin(Context c, Item n) {
        return switch(n.kind()) {
            case MESSAGE -> tr(c,"消息","Messages");
            case IMAGE -> tr(c,"图库","Gallery");
            case NORMAL -> n.app()==100?tr(c,"日历","Calendar"):tr(c,"天气","Weather");
            case LONG -> tr(c,"出行","Travel");
            case CALL -> tr(c,"来电","Incoming call");
            case LIVE -> tr(c,"实况 · 计时器","Live · Timer");
            case MEDIA -> tr(c,"音乐","Music");
            case PROGRESS -> tr(c,"文件","Files");
            case ONGOING -> tr(c,"系统服务","System service");
            case CUSTOM -> tr(c,"行程卡片","Trip card");
        };
    }

    static String title(Context c, Item n) {
        return switch (n.kind()) {
            case MESSAGE -> n.id().user()==0?tr(c,"林溪","Lin"):tr(c,"云朵","Yun");
            case IMAGE -> tr(c,"那年今日","On this day");
            case NORMAL -> n.app()==100 ? tr(c,"日程提醒 ","Reminder ")+(n.id().key()-99)
                    : tr(c,"多云转晴","Partly cloudy");
            case LONG -> tr(c,"周末出行提示","Weekend travel");
            case CALL -> tr(c,"小夏","Xia");
            case LIVE -> "04:26";
            case MEDIA -> tr(c,"松间","In the Pines");
            case PROGRESS -> tr(c,"正在传输文件","Transferring files");
            case ONGOING -> tr(c,"正在共享网络","Sharing your connection");
            case CUSTOM -> tr(c,"山海线 · A16","Coastal route · A16");
        };
    }

    static String body(Context c,Item n) {
        return switch (n.kind()) {
            case MESSAGE -> n.revision()==1 ? tr(c,"周末一起去湖边看日落吗？","Sunset by the lake this weekend?")
                    : tr(c,"我带了相机。桥边见！","I have the camera. Meet at the bridge!");
            case IMAGE -> tr(c,"湖畔 · 1 年前","By the lake · A year ago");
            case NORMAL -> n.app()==100 ? tr(c,"摄影散步 · 东岸步道","Photo walk · East trail")
                    : tr(c,"午后 22°，风力较弱。","Light breeze, 22° this afternoon.");
            case LONG -> tr(c,"湖滨公园北门正在施工。请从东门进入，沿左侧步道步行约十分钟到达观景台。日落后步道照明较暗，返程可搭乘东门的接驳车。",
                    "The north gate is closed for repairs. Enter at the east gate and follow the left trail for ten minutes to the overlook. The path is dim after sunset. A shuttle leaves from the east gate.");
            case CALL -> tr(c,"来电 · 移动电话示例","Incoming call · Mobile sample");
            case LIVE -> tr(c,"距离日落","Until sunset");
            case MEDIA -> tr(c,"音乐 · 本机示例","Music · This device");
            case PROGRESS -> "68%  ·  17 / 25";
            case ONGOING -> tr(c,"个人热点已开启","Hotspot is on");
            case CUSTOM -> tr(c,"东湖    →    望海","East Lake    →    Ocean View");
        };
    }

    static String masked(Context c, Item n) {
        if (n.profileLocked()) return tr(c,"工作资料已锁定","Work profile locked");
        if (n.appLocked()) return tr(c,"应用已锁定","App locked");
        return tr(c,"解锁后查看内容","Unlock to see details");
    }

    static int color(Item n) {
        return switch(n.kind()) {
            case CALL, MESSAGE -> 0xff14734f;
            case IMAGE, MEDIA -> 0xffb93d67;
            case NORMAL, LONG, CUSTOM -> 0xff275bcc;
            case PROGRESS, ONGOING -> 0xff50627c;
            case LIVE -> 0xffa95019;
        };
    }
}
