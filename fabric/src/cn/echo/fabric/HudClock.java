package cn.echo.fabric;

/** Track only the visible HUD content. The glass layer has its own clock. */
final class HudClock {
    static final int CARD_SPAN=202,ISLAND_WIDTH=584;
    private enum View { FOLD, MUTED, SOLO, SHARED, CONTAINER, FIXED, CARD, ISLAND }
    private View view;
    private int revision,layout,dirty,parts,line,bar;
    private boolean dark,blur;
    private long value,position;
    private double fill,slide;
    int layout(){return layout;}
    double boundary(){return fill;}
    long position(){return position;}
    boolean stationaryLyric(){return line>=0&&slide==0;}

    static int islandInset(Settings s){
        boolean cover=s.has(Settings.COVER),vinyl=s.has(Settings.VINYL);
        return cover&&vinyl?164:cover||vinyl?104:36;
    }
    static int barPixels(int span,long position,long duration){
        return (int)(span*Settings.unit(position/(double)Math.max(1,duration)));
    }

    int stamp(PlayerModel m,boolean closing,boolean module,int progress,long now){
        Settings s=m.prefs;
        View next;
        long counter=0;
        int index=-1,pixels=0;
        double edge=0,shift=0;
        position=m.position();
        // Match Deck.hud priority. A covered lyric must not keep the raster busy.
        if(closing){next=View.FOLD;counter=now;}
        else if(module)next=m.muted?View.MUTED:m.solo?View.SOLO:View.SHARED;
        else if(progress>=0){next=View.CONTAINER;counter=progress;}
        else{
            next=s.overlay==2?View.FIXED:s.overlay==3?View.CARD:View.ISLAND;
            if(next!=View.FIXED&&m.track!=null){
                // The label advances in seconds. The bar advances at integer layout pixels.
                if(next==View.CARD||s.has(Settings.TIME))counter=position/1000;
                int span=next==View.CARD?CARD_SPAN:ISLAND_WIDTH-islandInset(s)-36;
                pixels=barPixels(span,position,m.track.ms);
            }
            if(next==View.FIXED||next==View.ISLAND&&s.has(Settings.WORDS))index=m.index(position);
            if(index>=0){
                java.util.List<PlayerModel.Lyric> rows=m.displayedLines();
                PlayerModel.Lyric row=rows.get(index);
                long end=index+1<rows.size()?rows.get(index+1).at:m.track==null?row.at+4000:m.track.ms;
                edge=Karaoke.boundary(row,position,end);
                if(next==View.FIXED)shift=Karaoke.offset(m,index,position);
            }
        }
        boolean night=s.dark();
        // A surface can skip several stamps before its next render. Compare cumulative
        // layout revisions so an intervening change of cover, line or clock is not lost.
        boolean changed=view!=next||value!=counter||bar!=pixels||line!=index||slide!=shift||
           dirty!=m.dirty||parts!=s.parts()||dark!=night||blur!=s.blur;
        if(changed)layout++;
        if(changed||fill!=edge){
            view=next;value=counter;bar=pixels;line=index;fill=edge;slide=shift;
            dirty=m.dirty;parts=s.parts();dark=night;blur=s.blur;
            revision++;
        }
        return revision;
    }
}
