package cn.echo.fabric;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;

public final class ControlTest {
    private static void require(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    private static PlayerModel model(){
        var m=new PlayerModel(p->{},Runnable::run);
        m.prefs.sounds=false;m.prefs.reduced=true;
        return m;
    }
    private static BufferedImage draw(PlayerModel m,int x,int y){
        var canvas=new BufferedImage(Deck.W,Deck.H,BufferedImage.TYPE_INT_ARGB);
        new Deck(m).menu(canvas,x,y,true);
        return canvas;
    }
    private static Rectangle footprint(BufferedImage a,BufferedImage b,int top){
        Rectangle changed=null;
        for(int y=top-2;y<top+40;y++)for(int x=10;x<171;x++)
            if(a.getRGB(x,y)!=b.getRGB(x,y)){
                if(changed==null)changed=new Rectangle(x,y,1,1);
                else changed.add(new Rectangle(x,y,1,1));
            }
        return changed;
    }
    private static void nav(){
        var m=model();
        var idle=draw(m,0,0);
        for(String page:new String[]{"search","settings"}){
            int y=page.equals("search")?124:448;
            m.page("home");
            var over=draw(m,65,y+18);
            m.page(page);
            var chosen=draw(m,0,0);
            var both=draw(m,65,y+18);
            var hover=footprint(idle,over,y);
            var selected=footprint(idle,chosen,y);
            require(hover!=null&&hover.equals(selected),page+" hover "+hover+" vs selection "+selected);
            require(hover.equals(footprint(idle,both,y)),"hover on active has a second outline");
            if(y==448)require(hover.getMaxX()<=126,"theme shortcut is inside settings highlight");
            for(int j=0;j<12;j++)for(int i=0;i<12;i++){
                int x=hover.x+i,py=y+j;
                // Ignore subpixel coverage that rounds to zero only on the dimmer pass.
                int a=Math.abs(light(idle.getRGB(x,py))-light(over.getRGB(x,py)));
                int b=Math.abs(light(idle.getRGB(x,py))-light(chosen.getRGB(x,py)));
                require(Math.max(a,b)<5||Math.min(a,b)>0,"mismatched corner at "+i+","+j+" deltas "+a+"/"+b);
            }
        }
    }
    private static void spacing(){
        var m=model();m.page("settings");
        var d=new Deck(m);
        var image=draw(m,0,0);
        d.menu(image,0,0,true);
        require(d.click(240,152)&&m.prefs.theme==0,"left column missing first inset");
        require(!d.click(608,152),"column gutter must not select an option");
        require(d.click(976,152)&&m.prefs.fps==5,"right column missing last segment");
        require(!d.click(990,152),"frame control spills into right padding");
        d.menu(image,0,0,true);
        require(d.click(234,330),"scale track left edge");
        d.drag(584);d.release();
        require(m.prefs.uiScale==160,"scale track right edge");
        m.page("home");d.menu(image,0,0,true);
        require(!d.click(376,626)&&!d.click(664,626),"playback buttons must have symmetric margins");
    }
    private static int light(int pixel){
        return ((pixel>>16&255)*213+(pixel>>8&255)*715+(pixel&255)*72)/1000;
    }
    private static void palette(){
        var m=model();m.page("colors");
        var deck=new Deck(m);
        var canvas=draw(m,0,0);
        for(int preset=0;preset<6;preset++){
            m.prefs.preset(preset);
            deck.menu(canvas,0,0,true);
            require(deck.click(508,186),"select green gradient");
            deck.release();
            require(m.prefs.preset==preset,"changing colour replaced glass style "+preset);
            deck.menu(canvas,0,0,true);
            int c=canvas.getRGB(274,464);
            require((c>>8&255)>(c>>16&255)+55,"slider lost green palette in style "+preset);
        }
        m.prefs.preset(1);m.prefs.scheme=Palette.CUSTOM;
        for(int theme=0;theme<=1;theme++)for(int level:new int[]{0,100}){
            m.prefs.theme=theme;m.prefs.satA=m.prefs.satB=0;
            m.prefs.lightA=m.prefs.lightB=level;
            var card=draw(m,0,0);
            int luma=light(card.getRGB(444,396));
            require(theme==1?luma<115:luma>160,"selected colour card obscures its label at "+level+"% in theme "+theme+" luma="+luma);
        }
    }
    private static int iconPixels(BufferedImage frame){
        int count=0;
        for(int y=85;y<111;y++)for(int x=24;x<50;x++)if(light(frame.getRGB(x,y))>178)count++;
        return count;
    }
    private static Rectangle solidIcon(BufferedImage frame){
        var solid=new Rectangle(37,98,1,1);
        for(int y=85;y<111;y++)for(int x=24;x<50;x++)
            if(light(frame.getRGB(x,y))>235)solid.add(x,y);
        return solid;
    }
    private static void tooltip()throws InterruptedException{
        var m=model();m.page("lyrics");
        var deck=new Deck(m);
        var image=draw(m,0,0);
        deck.menu(image,44,40,true);
        require(light(image.getRGB(24,25))<110,"tooltip obscures top-left collapse button");
        int key=deck.frameKey(44,40,false);
        Thread.sleep(510);
        require(key!=deck.frameKey(44,40,false),"idle frame did not wake to draw tooltip");
        deck.menu(image,44,40,true);
        require(light(image.getRGB(24,25))<110,"late tooltip overlaps collapse button");
        require(light(image.getRGB(33,81))>140,"missing tooltip below collapse button");
    }
    private static void selection()throws InterruptedException{
        var m=model();m.page("settings");m.prefs.theme=1;m.prefs.fps=0;m.prefs.reduced=false;
        var deck=new Deck(m);
        var image=draw(m,0,0);
        deck.menu(image,0,0,true);
        int seam=light(image.getRGB(690,141));
        require(deck.click(720,150),"select adjacent frame rate");
        deck.release();
        deck.menu(image,720,150,true);
        Thread.sleep(105);
        deck.menu(image,720,150,true);
        int joined=light(image.getRGB(690,141));
        require(joined>seam+18,"selection must span both rounded ends "+seam+" -> "+joined);
        m.prefs.reduced=true;
        deck.menu(image,720,150,true);
        require(light(image.getRGB(690,141))<=seam+5,"reduced motion must settle immediately");
    }
    private static void press()throws InterruptedException{
        var m=model();m.prefs.reduced=false;
        var deck=new Deck(m);
        var frame=draw(m,0,0);
        deck.menu(frame,37,98,true);
        int idle=iconPixels(frame);
        require(deck.click(37,98),"press home");
        Thread.sleep(115);
        deck.menu(frame,37,98,true);
        int held=iconPixels(frame);
        require(idle>30&&held<idle*.84,"already selected icon did not compress "+idle+" -> "+held);
        deck.release();
        Thread.sleep(360);
        deck.menu(frame,37,98,true);
        require(iconPixels(frame)==idle,"icon did not settle after release");
        var bounds=solidIcon(frame);
        m.prefs.reduced=true;
        deck.click(37,98);deck.menu(frame,37,98,true);
        // Holding also brightens the background behind the anti-aliased outline.
        require(bounds.equals(solidIcon(frame)),"reduced motion should retain icon size");
    }
    public static void main(String[] args)throws Exception{
        if(args.length==0||args[0].equals("selection"))selection();
        if(args.length==0||args[0].equals("palette"))palette();
        if(args.length==0||args[0].equals("nav"))nav();
        if(args.length==0||args[0].equals("press"))press();
        if(args.length==0||args[0].equals("tooltip"))tooltip();
        if(args.length==0||args[0].equals("spacing"))spacing();
        System.out.println("PASS control footprints, independent glass styles and palette contrast");
    }
}
