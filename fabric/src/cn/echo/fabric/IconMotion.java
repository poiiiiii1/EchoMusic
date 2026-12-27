package cn.echo.fabric;

/** Each button has two independent transitions: emphasis and the represented action. */
final class IconMotion {
    private static final int STEPS=Words.ICON_STEPS;
    private static final class Channel {
        long start;
        double from,value;
        int target;
        void set(int next,long now,boolean snap){
            double t=LyricMotion.ease((now-start)/170.);
            value=from+(target-from)*t;
            if(target!=next){from=value;target=next;start=now;}
            if(snap){from=value=target;start=0;}
        }
        int step(){return (int)Math.round(value);}
        boolean moving(long now){return from!=target&&now-start<170;}
    }
    private final Channel highlight=new Channel(),action=new Channel();
    private String first,last;
    void update(String name,boolean hot,long now,boolean reduced){
        boolean init=first==null||!name.equals(first)&&!name.equals(last);
        if(init){
            if(name.equals("play")||name.equals("pause")){first="play";last="pause";}
            else if(name.equals("volume")||name.equals("mute")){first="volume";last="mute";}
            else first=last=name;
        }
        action.set(name.equals(first)?0:STEPS,now,init||reduced);
        highlight.set(hot?STEPS:0,now,init||reduced);
    }
    int level(){return highlight.step();}
    int change(){return action.step();}
    String from(){return first;}
    String to(){return last;}
    boolean moving(long time){return highlight.moving(time)||action.moving(time);}
}
