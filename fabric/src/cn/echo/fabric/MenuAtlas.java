package cn.echo.fabric;

import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import static org.lwjgl.opengl.GL32C.*;

/** Render-thread atlas. All coordinates, including offsets from the baseline, are physical pixels. */
final class MenuAtlas {
    static final int SIZE=2048;
    record Tile(int x,int y,int w,int h,int dx,int dy){}
    private record Label(String value,Font font,int offset){}
    private record Icon(String from,String to,int size,int action,int highlight){}
    private record Disc(int size,Color sub,Color raised,Color card){}
    private static final class Shelf {
        final int y,height;
        int x,frame;
        Shelf(int y,int height){this.y=y;this.height=height;}
    }
    private final ArrayList<Shelf> rows=new ArrayList<>();
    private final Shelf[] rowAt=new Shelf[SIZE];
    private final Map<Object,Tile> tiles=new HashMap<>();
    // Cached GPU pixels need not retain decoded album images after PlayerModel evicts them.
    private final WeakHashMap<BufferedImage,Map<Integer,Tile>> covers=new WeakHashMap<>();
    private int texture,used,frame;
    private boolean uploaded;
    boolean uploaded(){return uploaded;}
    private double scale;
    private FontRenderContext metrics;

    static final class Full extends IllegalStateException {
        Full(){super("Menu atlas capacity exceeded");}
    }
    void reset(){
        for(Shelf row:rows)rowAt[row.y]=null;
        rows.clear();tiles.clear();covers.clear();used=0;
    }
    private Tile touch(Tile tile){
        rowAt[tile.y()-1].frame=frame;
        return tile;
    }
    private void trim(){
        // The previous page is already in the compositor. Keep rows used by the
        // most recent batch and reclaim only inactive rows between batches.
        boolean changed=rows.removeIf(row->{
            if(row.frame==frame)return false;
            rowAt[row.y]=null;used-=row.height;
            return true;
        });
        if(!changed)return;
        tiles.values().removeIf(tile->rowAt[tile.y()-1]==null);
        for(Map<Integer,Tile> sizes:covers.values())
            sizes.values().removeIf(tile->rowAt[tile.y()-1]==null);
    }
    void begin(double scale){
        uploaded=false;
        if(texture==0){
            texture=glGenTextures();
            glBindTexture(GL_TEXTURE_2D,texture);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,SIZE,SIZE,0,GL_RGBA,GL_UNSIGNED_BYTE,(ByteBuffer)null);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        }else glBindTexture(GL_TEXTURE_2D,texture);
        if(this.scale!=scale){
            reset();
            this.scale=scale;
            metrics=new FontRenderContext(AffineTransform.getScaleInstance(scale,scale),true,false);
        }else if(used>SIZE-896)trim();
        frame++;
    }
    private Tile upload(BufferedImage bitmap,int dx,int dy){
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        Shelf row=null;
        for(Shelf candidate:rows){
            if(candidate.height>=h&&candidate.height<=h+16&&candidate.x+w<=SIZE&&(row==null||candidate.height<row.height))
                row=candidate;
        }
        if(row==null){
            int height=(h+7)&~7;
            int y=0,index=0;
            for(Shelf candidate:rows){
                if(candidate.y-y>=height)break;
                y=candidate.y+candidate.height;
                index++;
            }
            if(w>SIZE||y+height>SIZE)throw new Full();
            row=new Shelf(y,height);rows.add(index,row);rowAt[y]=row;used+=height;
        }
        int[] pixels=((DataBufferInt)bitmap.getRaster().getDataBuffer()).getData();
        // Replicate the outer texels so linear filtering never samples a neighbouring tile.
        for(int p=w;p<(h-1)*w;p+=w){
            pixels[p]=pixels[p+1];pixels[p+w-1]=pixels[p+w-2];
        }
        System.arraycopy(pixels,w,pixels,0,w);
        System.arraycopy(pixels,(h-2)*w,pixels,(h-1)*w,w);
        uploaded=true;
        glTexSubImage2D(GL_TEXTURE_2D,0,row.x,row.y,w,h,GL_BGRA,GL_UNSIGNED_INT_8_8_8_8_REV,pixels);
        Tile tile=new Tile(row.x+1,row.y+1,w-2,h-2,dx,dy);
        row.x+=w;
        return touch(tile);
    }
    private Graphics2D brush(BufferedImage bitmap,int dx,int dy){
        Graphics2D g=bitmap.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        g.translate(1-dx,1-dy);g.scale(scale,scale);
        g.setColor(Color.WHITE);
        return g;
    }
    Tile text(String value,Font font){return text(value,font,0);}
    Tile text(String value,Font font,int pixelOffset){
        Label key=new Label(value,font,pixelOffset);
        Tile cached=tiles.get(key);
        if(cached!=null)return touch(cached);
        Rectangle2D bounds=font.getStringBounds(value,metrics);
        int dx=(int)Math.floor(bounds.getX()*scale)-2+pixelOffset;
        int dy=(int)Math.floor(bounds.getY()*scale)-2;
        int w=Math.max(1,Math.min(SIZE-2,(int)Math.ceil(bounds.getMaxX()*scale)+2-dx));
        int h=Math.max(1,(int)Math.ceil(bounds.getMaxY()*scale)+2-dy);
        BufferedImage bitmap=new BufferedImage(w+2,h+2,BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g=brush(bitmap,dx,dy);
        g.setFont(font);g.drawString(value,0,0);g.dispose();
        Tile tile=upload(bitmap,dx,dy);
        tiles.put(key,tile);return tile;
    }
    Tile icon(String from,String to,int size,int action,int highlight){
        Icon key=new Icon(from,to,size,action,highlight);
        Tile cached=tiles.get(key);
        if(cached!=null)return touch(cached);
        int side=(int)Math.ceil(scale*size)+4;
        BufferedImage bitmap=new BufferedImage(side+2,side+2,BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g=brush(bitmap,-2,-2);
        Words.transition(g,from,to,0,0,size,Color.WHITE,action,highlight);g.dispose();
        Tile tile=upload(bitmap,-2,-2);
        tiles.put(key,tile);return tile;
    }
    Tile image(BufferedImage image,int size){
        Map<Integer,Tile> sizes=covers.computeIfAbsent(image,key->new HashMap<>());
        Tile cached=sizes.get(size);
        if(cached!=null)return touch(cached);
        int side=Math.max(1,(int)Math.round(size*scale));
        BufferedImage bitmap=new BufferedImage(side+2,side+2,BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g=bitmap.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,Deck.interpolation(image,side));
        g.drawImage(image,1,1,side,side,null);g.dispose();
        Tile tile=upload(bitmap,0,0);
        sizes.put(size,tile);return tile;
    }
    Tile record(int size,Color sub,Color raised,Color card){
        Disc key=new Disc(size,sub,raised,card);
        Tile cached=tiles.get(key);
        if(cached!=null)return touch(cached);
        int side=Math.max(1,(int)Math.round(size*scale));
        BufferedImage bitmap=new BufferedImage(side+2,side+2,BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g=brush(bitmap,0,0);
        g.setPaint(new GradientPaint(0,0,sub,size,size,card));
        g.fillOval(size/16,size/16,size*7/8,size*7/8);
        g.setColor(raised);
        for(int d=size*7/8;d>size/3;d-=4)g.drawOval((size-d)/2,(size-d)/2,d,d);
        g.setColor(card);g.fillOval(size*3/8,size*3/8,size/4,size/4);g.dispose();
        Tile tile=upload(bitmap,0,0);
        tiles.put(key,tile);return tile;
    }
    void close(){
        if(texture!=0)glDeleteTextures(texture);
        texture=0;reset();
    }
}
