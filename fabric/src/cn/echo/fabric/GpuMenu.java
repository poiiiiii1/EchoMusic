package cn.echo.fabric;

import java.awt.Color;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL32C.*;

/** Cached transparent UI layer. Geometry, not a full raster, crosses the bus each update. */
final class GpuMenu implements Deck.Painter {
    private static final int STRIDE=17;
    private final MenuAtlas atlas=new MenuAtlas();
    private static final int QUAD=STRIDE*6;
    private FloatBuffer vertices=BufferUtils.createFloatBuffer(QUAD*1024);
    private FloatBuffer last=BufferUtils.createFloatBuffer(QUAD*1024);
    private final int[] savedScissor=new int[4];
    private boolean clipped;
    private final int[] viewport=new int[4];
    private final float[] transparent=new float[4];
    private int vao,vbo,program,blit,fbo,front,previous,width,height;
    private int resolution,blendUniform,alphaUniform,baseUniform,flipUniform;
    private static final int[] LAYERS={GL_COLOR_ATTACHMENT0,GL_COLOR_ATTACHMENT1};
    private int glassMask,lightA,lightB;
    private int snapshot;
    private Motion motion,requestedMotion;
    private Color base,requestedBase;
    private boolean interrupted;
    private double sx,sy;
    private boolean valid;
    private long transitionStart;
    private Rectangle bounds;
    private BufferedImage metrics;

    private static final String VERTEX="""
        #version 150
        in vec4 posUV;
        in vec4 color;
        in vec4 local;
        in vec2 shape;
        in vec3 endColor;
        flat out vec3 stopColor;
        uniform vec2 resolution;
        out vec2 uv;
        out vec4 tint;
        out vec4 rect;
        flat out vec2 style;
        void main(){
            gl_Position=vec4(posUV.xy*2./resolution-1.,0.,1.);
            uv=posUV.zw; tint=color; rect=local; style=shape; stopColor=endColor;
        }
        """;
    private static final String FRAGMENT="""
        #version 150
        uniform sampler2D atlas;
        in vec2 uv;
        in vec4 tint;
        in vec4 rect;
        flat in vec2 style;
        flat in vec3 stopColor;
        out vec4 material;
        out vec4 result;
        """+GlassSkin.GLSL+"""
        void main(){
            vec4 c=tint;
            float gloss=0.;
            if(uv.x>=0.)c*=texture(atlas,uv);
            if(style.y<0.){
                vec2 p=clamp(.5+.5*rect.xy/max(rect.zw,vec2(.001)),0.,1.);
                if(style.y< -3.5){
                    c=glassSkin(rect.xy,rect.zw,style.x,tint,stopColor,int(-style.y+.5),gloss);
                }else if(style.y< -2.5){
                    c.rgb=mix(vec3(1.),tint.rgb,p.x)*(1.-p.y);
                }else if(style.y< -1.5){
                    c.rgb=clamp(abs(fract(p.x+vec3(0.,2./3.,1./3.))*6.-3.)-1.,0.,1.);
                }else{
                    c.rgb=mix(tint.rgb,stopColor,clamp(p.x*.9+p.y*.1,0.,1.));
                }
            }
            if(style.x>0.){
                vec2 q=abs(rect.xy)-rect.zw+style.x;
                float d=length(max(q,0.))+min(max(q.x,q.y),0.)-style.x;
                float aa=max(.5,fwidth(d)*.6);
                float coverage=1.-smoothstep(-aa,aa,d);
                if(style.y>0.)coverage*=smoothstep(-aa,aa,d+style.y);
                c*=coverage;
            }
            result=c;
            // The same alpha masks reflections behind artwork and glyphs.
            material=vec4(gloss*c.a,0.,0.,c.a);
        }
        """;
    private static final String SCREEN_VERTEX="""
        #version 150
        out vec2 uv;
        uniform bool snapshot;
        void main(){
            vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
            gl_Position=vec4(p*2.-1.,0.,1.);
            uv=snapshot?p:vec2(p.x,1.-p.y);
        }
        """;
    private static final String SCREEN_FRAGMENT="""
        #version 150
        in vec2 uv;
        uniform sampler2D currentPage;
        uniform sampler2D previousPage;
        uniform sampler2D glassMask;
        uniform vec4 lightA,lightB;
        // Signed visibility (old - / new +), content top and pixel-aligned translation.
        uniform vec4 motion;
        uniform vec4 panelBounds;
        uniform vec4 base;
        uniform float opacity;
        out vec4 result;
        void main(){
            vec2 q=uv*vec2(1040.,672.);
            vec2 maskAt=uv;
            float visible=1.;
            vec4 c;
            bool tab=motion.y>6.;
            bool immersive=motion.y==1.;
            vec2 low=tab?max(panelBounds.xy,vec2(0.,motion.y)):vec2(immersive?10.:184.,6.);
            vec2 high=tab?panelBounds.zw:vec2(1030.,552.);
            if(motion.y>0.&&all(greaterThanEqual(q,low))&&all(lessThan(q,high))){
                // Fade through the glass so labels from two pages never occupy the same pixel.
                vec2 at=clamp(uv-motion.zw,low/vec2(1040.,672.),high/vec2(1040.,672.));
                vec4 page=motion.x<0.?texture(previousPage,at):texture(currentPage,at);
                c=mix(base,page,abs(motion.x));
                maskAt=at;
                visible=max(motion.x,0.);
                // Keep the glass rim fixed. End the blend inside the padding, before any controls.
                if(tab){
                    vec2 inset=min(q-low,high-q);
                    float weight=smoothstep(0.,8.,min(inset.x,inset.y));
                    if(weight<1.){
                        c=mix(texture(currentPage,uv),c,weight);
                        maskAt=mix(uv,maskAt,weight);
                        visible=mix(1.,visible,weight);
                    }
                }
            }else c=texture(currentPage,uv);
            // Move the light over cached glass without updating the page geometry.
            if(lightB.w!=0.){
                float mask=texture(glassMask,maskAt).r*visible;
                float phase=lightA.w;
                float u=uv.x+.24*uv.y+.16*uv.y*(1.-uv.y);
                float x=abs(fract(u-phase+.5)-.5);
                float y=abs(fract(uv.y*.66-uv.x*.48-phase+.16)-.5);
                float band=1.-smoothstep(.0,.20,x);
                float glint=1.-smoothstep(.0,.046,x);
                float crossLight=1.-smoothstep(.0,.17,y);
                vec3 hue=mix(lightA.rgb,lightB.rgb,clamp(.18+.54*uv.x+.46*crossLight,0.,1.));
                vec3 beam=lightB.w>0.?mix(hue,vec3(1.),.30+.42*glint):hue*.48;
                float gain=(.37*band+.43*glint+.29*crossLight)*abs(lightB.w)*mask;
                c.rgb=mix(c.rgb,beam*c.a,min(.84,gain));
            }
            result=c*opacity;
        }
        """;

    private static int shader(int type,String source){
        int id=glCreateShader(type);
        glShaderSource(id,source);glCompileShader(id);
        if(glGetShaderi(id,GL_COMPILE_STATUS)==0){
            String log=glGetShaderInfoLog(id);glDeleteShader(id);throw new IllegalStateException(log);
        }
        return id;
    }
    private static int link(String vertex,String fragment){
        int v=shader(GL_VERTEX_SHADER,vertex),f=0,p=0;
        try{
            f=shader(GL_FRAGMENT_SHADER,fragment);p=glCreateProgram();
            glAttachShader(p,v);glAttachShader(p,f);
            String[] names={"posUV","color","local","shape","endColor"};
            for(int i=0;i<names.length;i++)glBindAttribLocation(p,i,names[i]);
            glBindFragDataLocation(p,0,"result");
            glBindFragDataLocation(p,1,"material");
            glLinkProgram(p);
            if(glGetProgrami(p,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(p));
            return p;
        }catch(RuntimeException ex){if(p!=0)glDeleteProgram(p);throw ex;}
        finally{glDeleteShader(v);if(f!=0)glDeleteShader(f);}
    }
    private void init(){
        program=link(VERTEX,FRAGMENT);blit=link(SCREEN_VERTEX,SCREEN_FRAGMENT);
        resolution=glGetUniformLocation(program,"resolution");
        blendUniform=glGetUniformLocation(blit,"motion");
        baseUniform=glGetUniformLocation(blit,"base");
        flipUniform=glGetUniformLocation(blit,"snapshot");
        alphaUniform=glGetUniformLocation(blit,"opacity");
        glUseProgram(blit);
        glUniform4f(glGetUniformLocation(blit,"panelBounds"),
            Deck.MAIN+Deck.S,Deck.PANEL_TOP+Deck.S,Deck.RIGHT-Deck.S,Deck.PANEL_BOTTOM-Deck.S);
        glUniform1i(glGetUniformLocation(blit,"previousPage"),1);
        lightA=glGetUniformLocation(blit,"lightA");lightB=glGetUniformLocation(blit,"lightB");
        glUniform1i(glGetUniformLocation(blit,"glassMask"),2);
        vao=glGenVertexArrays();vbo=glGenBuffers();fbo=glGenFramebuffers();
        glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);
        for(int i=0;i<5;i++){
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i,i==4?3:i==3?2:4,GL_FLOAT,false,STRIDE*4,i==4?56L:16L*i);
        }
        front=glGenTextures();previous=glGenTextures();glassMask=glGenTextures();
    }
    private static void allocate(int texture,int w,int h,boolean mask){
        glBindTexture(GL_TEXTURE_2D,texture);
        glTexImage2D(GL_TEXTURE_2D,0,mask?GL_R8:GL_RGBA8,w,h,0,mask?GL_RED:GL_RGBA,GL_UNSIGNED_BYTE,0L);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    }

    // Restore the driver's actual state, including all three texture units, to match Minecraft's state cache.
    private int active,tex0,tex1,tex2,array,boundProgram,drawBuffer,vertexBuffer;
    private int src,dst,srcAlpha,dstAlpha;
    private boolean depth,scissor,cull,blend;
    private void save(){
        active=glGetInteger(GL_ACTIVE_TEXTURE);array=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        boundProgram=glGetInteger(GL_CURRENT_PROGRAM);
        glActiveTexture(GL_TEXTURE2);tex2=glGetInteger(GL_TEXTURE_BINDING_2D);
        glActiveTexture(GL_TEXTURE1);tex1=glGetInteger(GL_TEXTURE_BINDING_2D);
        glActiveTexture(GL_TEXTURE0);tex0=glGetInteger(GL_TEXTURE_BINDING_2D);
        glGetIntegerv(GL_VIEWPORT,viewport);
        depth=glIsEnabled(GL_DEPTH_TEST);scissor=glIsEnabled(GL_SCISSOR_TEST);
        cull=glIsEnabled(GL_CULL_FACE);blend=glIsEnabled(GL_BLEND);
        src=glGetInteger(GL_BLEND_SRC_RGB);dst=glGetInteger(GL_BLEND_DST_RGB);
        srcAlpha=glGetInteger(GL_BLEND_SRC_ALPHA);dstAlpha=glGetInteger(GL_BLEND_DST_ALPHA);
        glDisable(GL_DEPTH_TEST);glDisable(GL_SCISSOR_TEST);glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
    }
    private void restore(){
        glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        glUseProgram(boundProgram);glBindVertexArray(array);
        glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,tex2);
        glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,tex1);
        glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,tex0);glActiveTexture(active);
        glBlendFuncSeparate(src,dst,srcAlpha,dstAlpha);
        if(!blend)glDisable(GL_BLEND);
        if(depth)glEnable(GL_DEPTH_TEST);
        if(scissor)glEnable(GL_SCISSOR_TEST);
        if(cull)glEnable(GL_CULL_FACE);
    }
    int width(){return width;}
    int height(){return height;}
    @Override public double scale(){return sx;}
    void cancelTransition(){motion=null;transitionStart=0;}
    boolean sized(int w,int h){return width==w&&height==h&&valid;}
    void warm(int w,int h){update(w,h,null,null);}
    void update(int w,int h,Deck deck,Consumer<BufferedImage> layout){
        save();
        drawBuffer=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        vertexBuffer=glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int row=glGetInteger(GL_UNPACK_ROW_LENGTH),skip=glGetInteger(GL_UNPACK_SKIP_PIXELS),lines=glGetInteger(GL_UNPACK_SKIP_ROWS);
        int align=glGetInteger(GL_UNPACK_ALIGNMENT);
        try{
            if(program==0)init();
            if(w!=width||h!=height){
                width=w;height=h;sx=w/(double)Deck.W;sy=h/(double)Deck.H;
                valid=false;cancelTransition();
                if(snapshot!=0){glDeleteTextures(snapshot);snapshot=0;}
                allocate(front,w,h,false);allocate(previous,w,h,false);allocate(glassMask,w,h,true);
                metrics=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
            }
            glPixelStorei(GL_UNPACK_ROW_LENGTH,0);glPixelStorei(GL_UNPACK_SKIP_PIXELS,0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS,0);glPixelStorei(GL_UNPACK_ALIGNMENT,4);
            atlas.begin(sx);
            if(layout==null)return;
            requestedMotion=null;
            deck.painter=this;
            try{
                try{batch(layout);}
                catch(MenuAtlas.Full fragmented){
                    // The front page is self-contained. Repack just this page before falling back.
                    atlas.reset();
                    batch(layout);
                }
            }finally{deck.painter=null;}
            if(deck.reduced())cancelTransition();
            vertices.flip();
            // An identical stream can name different pixels after atlas eviction or upload.
            if(valid&&requestedMotion==null&&!atlas.uploaded()&&!damage())return;
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
            glViewport(0,0,w,h);
            if(valid&&requestedMotion!=null)startTransition();
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,front,0);
            if(!valid)glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT1,GL_TEXTURE_2D,glassMask,0);
            glDrawBuffers(LAYERS);
            if(!valid&&glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete menu framebuffer");
            glClearBufferfv(GL_COLOR,0,transparent);
            glClearBufferfv(GL_COLOR,1,transparent);
            glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);
            glUseProgram(program);glUniform2f(resolution,w,h);
            glBufferData(GL_ARRAY_BUFFER,vertices,GL_STREAM_DRAW);
            glDrawArrays(GL_TRIANGLES,0,vertices.remaining()/STRIDE);
            FloatBuffer spare=last;last=vertices;vertices=spare;
            valid=true;
        }finally{
            if(clipped){
                glScissor(savedScissor[0],savedScissor[1],savedScissor[2],savedScissor[3]);
                glDisable(GL_SCISSOR_TEST);clipped=false;
            }
            glPixelStorei(GL_UNPACK_ROW_LENGTH,row);glPixelStorei(GL_UNPACK_SKIP_PIXELS,skip);
            glPixelStorei(GL_UNPACK_SKIP_ROWS,lines);glPixelStorei(GL_UNPACK_ALIGNMENT,align);
            glBindBuffer(GL_ARRAY_BUFFER,vertexBuffer);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,drawBuffer);restore();
        }
    }
    private void batch(Consumer<BufferedImage> render){
        bounds=null;vertices.clear();
        render.accept(metrics);
    }
    // Include both footprints of every moving quad. Scissoring the entire batch keeps
    // translucent layers in the original order, including the background beneath a thumb.
    private boolean damage(){
        if(vertices.limit()!=last.limit())return true;
        int first=vertices.mismatch(last);
        if(first<0)return false;
        float l=width,t=height,r=0,b=0;
        for(int i=first;i<vertices.limit();i++){
            if(vertices.get(i)==last.get(i))continue;
            int start=i-i%QUAD;
            for(int j=start;j<start+QUAD;j+=STRIDE){
                l=Math.min(l,Math.min(vertices.get(j),last.get(j)));
                t=Math.min(t,Math.min(vertices.get(j+1),last.get(j+1)));
                r=Math.max(r,Math.max(vertices.get(j),last.get(j)));
                b=Math.max(b,Math.max(vertices.get(j+1),last.get(j+1)));
            }
            i=start+QUAD-1;
        }
        int x=Math.max(0,(int)Math.floor(l)-2),y=Math.max(0,(int)Math.floor(t)-2);
        int w=Math.min(width,(int)Math.ceil(r)+2)-x,h=Math.min(height,(int)Math.ceil(b)+2)-y;
        if(w<=0||h<=0)return false;
        if(w<width||h<height){
            // The offscreen layer is flipped only at final composite. Its row zero is UI top.
            glGetIntegerv(GL_SCISSOR_BOX,savedScissor);
            glEnable(GL_SCISSOR_TEST);clipped=true;
            glScissor(x,y,w,h);
        }
        return true;
    }
    void draw(Deck deck,int left,int top,int w,int h,float opacity){
        var win=MinecraftClient.getInstance().getWindow();
        double xScale=win.getFramebufferWidth()/(double)win.getScaledWidth(),yScale=win.getFramebufferHeight()/(double)win.getScaledHeight();
        int x=(int)Math.round(left*xScale),y=(int)Math.round(top*yScale);
        int rw=(int)Math.round((left+w)*xScale)-x,rh=(int)Math.round((top+h)*yScale)-y;
        save();
        try{
            glViewport(x,win.getFramebufferHeight()-y-rh,rw,rh);
            composite(opacity,deck);
        }finally{restore();}
    }
    private record Motion(int dx,int dy,int top,int millis){
        private static int row(String page){
            if(page.startsWith("explore"))return 2;
            return switch(page){
                case "search" -> 1;
                case "home" -> 0;
                case "history" -> 4;
                case "library" -> 3;
                case "queue" -> 5;
                case "lyrics" -> 6;
                default -> Deck.tab(page)==5?6:7;
            };
        }
        static Motion between(String from,String to){
            int top=Deck.contentTop(from,to);
            if(top==1)return new Motion(0,to.equals("lyrics")?12:-12,top,190);
            if(top==184)return new Motion(10*Integer.signum(to.compareTo(from)),0,top,165);
            if(top>6)return new Motion(12*Integer.signum(Deck.tab(to)-Deck.tab(from)),0,top,175);
            if(to.equals("playlist")||to.startsWith("detail-"))return new Motion(16,0,6,205);
            if(from.equals("playlist")||from.startsWith("detail-"))return new Motion(-16,0,6,190);
            return new Motion(0,10*Integer.signum(row(to)-row(from)),6,195);
        }
    }
    private void startTransition(){
        // If the player clicks mid-flight, preserve the currently visible mixture on the GPU.
        boolean retarget=motion!=null&&progress()<1;
        if(retarget){
            if(snapshot==0){
                snapshot=glGenTextures();
                int bound=glGetInteger(GL_TEXTURE_BINDING_2D);
                allocate(snapshot,width,height,false);
                glBindTexture(GL_TEXTURE_2D,bound);
            }
            int atlasTexture=glGetInteger(GL_TEXTURE_BINDING_2D);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,snapshot,0);
            glDisable(GL_BLEND);
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            composite(1,null);
            glEnable(GL_BLEND);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D,atlasTexture);
            int spare=previous;
            previous=snapshot;
            snapshot=spare;
        }else{
            int spare=previous;
            previous=front;
            front=spare;
        }
        interrupted=retarget;
        motion=requestedMotion;
        base=requestedBase;
        transitionStart=System.nanoTime();
    }
    private float progress(){
        if(motion==null)return 1;
        return (float)Settings.unit((System.nanoTime()-transitionStart)/((interrupted?112:motion.millis)*1_000_000.));
    }
    private static void light(int location,int rgb,float value){
        glUniform4f(location,((rgb>>>16)&255)/255f,((rgb>>>8)&255)/255f,(rgb&255)/255f,value);
    }
    private void composite(float opacity,Deck deck){
        glUseProgram(blit);
        glBindVertexArray(vao);
        glUniform1i(flipUniform,deck==null?1:0);
        glUniform1f(alphaUniform,opacity);
        if(deck==null||deck.reduced())glUniform4f(lightB,0,0,0,0);
        else{
            float phase=deck.phase();
            light(lightA,deck.ambient(false,phase),phase/(float)(Math.PI*2));
            light(lightB,deck.ambient(true,phase),deck.gloss()*(deck.night()?1f:-.69f));
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D,glassMask);
        }
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D,front);
        float t=progress();
        if(t>=1){
            cancelTransition();
            glUniform4f(blendUniform,0,0,0,0);
        }else{
            float split=interrupted?.19f:.29f;
            boolean exiting=t<split;
            if(exiting){
                glActiveTexture(GL_TEXTURE1);
                glBindTexture(GL_TEXTURE_2D,previous);
            }
            float u=exiting?t/split:(1-t)/(1-split);
            double offset=exiting?-.46*u*u:u*u*u;
            float visibility=exiting?u*u-1:1-u*u;
            float a=base.getAlpha()/255f;
            glUniform4f(baseUniform,base.getRed()*a/255,base.getGreen()*a/255,base.getBlue()*a/255,a);
            glUniform4f(blendUniform,visibility,motion.top,
                (float)Math.rint(motion.dx*sx*offset)/width,(float)Math.rint(motion.dy*sy*offset)/height);
        }
        glDrawArrays(GL_TRIANGLES,0,3);
    }

    void close(){
        atlas.close();
        glDeleteProgram(program);glDeleteProgram(blit);
        glDeleteTextures(glassMask);glDeleteTextures(front);glDeleteTextures(previous);glDeleteTextures(snapshot);
        glDeleteFramebuffers(fbo);glDeleteBuffers(vbo);glDeleteVertexArrays(vao);
    }

    @Override public void transition(String from,String to,Color tint,Color card){
        requestedMotion=Motion.between(from,to);
        requestedBase=requestedMotion.top>6?card:tint;
    }
    @Override public void clip(Rectangle clip){bounds=clip;}
    @Override public void box(int x,int y,int w,int h,int radius,Color color,boolean border){
        quad(x*sx,y*sy,w*sx,h*sy,Math.min(Math.min(w,h)*.5,radius)*sx,border?sx:0,color,null,null);
    }
    @Override public void gradient(double x,double y,double w,double h,int radius,Color a,Color b,int mode){
        quad(x*sx,y*sy,w*sx,h*sy,Math.min(Math.min(w,h)*.5,radius)*sx,-mode,a,null,null,b);
    }
    @Override public void icon(String from,String to,int x,int y,int size,Color color,int action,int highlight,double push){
        MenuAtlas.Tile tile=atlas.icon(from,to,size,action,highlight);
        // Press the cached silhouette about its centre without adding atlas variants.
        double w=tile.w()*(1-.19*push),h=tile.h()*(1-.26*push);
        double left=Math.round((x+size*.5)*sx-tile.w()*.5)+(tile.w()-w)*.5;
        double top=Math.round((y+size*.5)*sy-tile.h()*.5)+(tile.h()-h)*.5;
        quad(left,top,w,h,0,0,color,tile,null);
    }
    @Override public void art(BufferedImage image,int x,int y,int size,int radius,int textureSize,Color sub,Color raised,Color card){
        MenuAtlas.Tile tile=image==null?atlas.record(textureSize,sub,raised,card):atlas.image(image,textureSize);
        quad(x*sx,y*sy,size*sx,size*sy,radius*sx,0,Color.WHITE,tile,null);
    }
    // Scale the same glyph tile continuously instead of rerasterizing at each font size.
    @Override public void lyric(String value,Font font,double x,double baseline,double scale,Color color,Rectangle2D clip){
        if(clip.isEmpty()||color.getAlpha()==0)return;
        double start=x*sx,y=baseline*sy;
        int chunk=MenuAtlas.SIZE-2;
        int offset=Math.max(0,(int)Math.floor((clip.getMinX()*sx-start)/(chunk*scale)))*chunk;
        for(;;){
            MenuAtlas.Tile tile=atlas.text(value,font,offset);
            quad(start+tile.dx()*scale,y+tile.dy()*scale,tile.w()*scale,tile.h()*scale,0,0,color,tile,clip);
            offset+=chunk;
            if(tile.w()<chunk||start+(offset-2)*scale>=clip.getMaxX()*sx)break;
        }
    }
    @Override public void text(String value,Font font,int x,int baseline,Color color,Rectangle2D clip){
        if(clip!=null&&clip.isEmpty())return;
        int start=(int)Math.round(x*sx),y=(int)Math.round(baseline*sy);
        int tileSize=MenuAtlas.SIZE-2;
        int offset=clip==null?0:Math.max(0,(int)Math.floor((clip.getMinX()*sx-start)/tileSize))*tileSize;
        for(;;){
            MenuAtlas.Tile tile=atlas.text(value,font,offset);
            quad(start+tile.dx(),y+tile.dy(),tile.w(),tile.h(),0,0,color,tile,clip);
            offset+=tileSize;
            if(tile.w()<tileSize||clip==null||start+offset-2>=clip.getMaxX()*sx)break;
        }
    }
    private void quad(double x,double y,double w,double h,double radius,double stroke,Color color,
                      MenuAtlas.Tile tile,Rectangle2D clip){
        quad(x,y,w,h,radius,stroke,color,tile,clip,color);
    }
    private void quad(double x,double y,double w,double h,double radius,double stroke,Color color,
                      MenuAtlas.Tile tile,Rectangle2D clip,Color end){
        double l=x,t=y,r=x+w,b=y+h;
        if(bounds!=null){
            l=Math.max(l,bounds.x*sx);t=Math.max(t,bounds.y*sy);
            r=Math.min(r,bounds.getMaxX()*sx);b=Math.min(b,bounds.getMaxY()*sy);
        }
        if(clip!=null){
            l=Math.max(l,clip.getMinX()*sx);t=Math.max(t,clip.getMinY()*sy);
            r=Math.min(r,clip.getMaxX()*sx);b=Math.min(b,clip.getMaxY()*sy);
        }
        if(r<=l||b<=t)return;
        double cx=x+w*.5,cy=y+h*.5;
        float a=color.getAlpha()/255f,k=a/255f;
        // Two triangles in submission order. Keep the original local coordinates when clipping.
        for(int i=0;i<6;i++){
            double px=i==1||i==2||i==4?r:l,py=i==2||i==4||i==5?b:t;
            double u=tile==null?-1:(tile.x()+(px-x)*tile.w()/w)/MenuAtlas.SIZE;
            double v=tile==null?-1:(tile.y()+(py-y)*tile.h()/h)/MenuAtlas.SIZE;
            double dx=px-cx,dy=py-cy;
            vertices.put((float)px).put((float)py).put((float)u).put((float)v);
            vertices.put(color.getRed()*k).put(color.getGreen()*k).put(color.getBlue()*k).put(a);
            vertices.put((float)dx).put((float)dy).put((float)(w*.5)).put((float)(h*.5));
            vertices.put((float)radius).put((float)stroke);
            vertices.put(end.getRed()/255f).put(end.getGreen()/255f).put(end.getBlue()/255f);
        }
    }
}
