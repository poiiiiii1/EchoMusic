package cn.echo.fabric;
import static org.lwjgl.opengl.GL32C.*;
import net.minecraft.client.MinecraftClient;

/** Sample the live framebuffer at low resolution, without CPU readback. */
final class GlassRenderer {
    int program,vao,fbo,tex;
    private int storageWidth,storageHeight;
    boolean failed;
    int parameters,opacityUniform,sceneWindow,night,toneA,toneB;
    void warm(){
        if(program!=0||failed)return;
        try{init();}catch(RuntimeException e){failed=true;System.err.println("EchoMusic glass fallback: "+e);}
    }
    private final int[] viewport=new int[4];
    int shader(int type,String src){
        int id=glCreateShader(type);glShaderSource(id,src);glCompileShader(id);
        if(glGetShaderi(id,GL_COMPILE_STATUS)==0){
            String message=glGetShaderInfoLog(id);
            glDeleteShader(id);
            throw new IllegalStateException(message);
        }
        return id;
    }
    void init(){
        int v=shader(GL_VERTEX_SHADER,"""
            #version 150
            uniform vec4 params;
            // Inverse allocation size (xy), current blit size (zw).
            uniform vec4 windowSize;
            out vec4 taps;
            flat out vec2 upper;
            out vec2 centered;
            flat out vec2 orbit;
            void main(){
                vec2 uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
                gl_Position=vec4(uv*2.-1.,0.,1.);
                vec2 at=uv*windowSize.zw;
                taps=vec4((at-.55)*windowSize.xy,(at+.55)*windowSize.xy);
                upper=(windowSize.zw-.5)*windowSize.xy;
                centered=(uv-.5)*params.xy;
                orbit=vec2(sin(params.w),cos(params.w));
            }
            """);
        int f=shader(GL_FRAGMENT_SHADER,"""
            #version 150
            uniform sampler2D scene;
            uniform vec4 params;
            uniform float opacity;
            in vec4 taps;
            flat in vec2 upper;
            in vec2 centered;
            flat in vec2 orbit;
            uniform bool night;
            uniform vec3 toneA,toneB;
            out vec4 result;
            float bloom(vec2 p){
                float w=max(0.,1.-dot(p,p));
                return w*w;
            }
            // Keep the pools under the text much softer than the rim, even on a bright scene.
            vec3 pane(vec3 sceneColor,vec2 p){
                float a=bloom((p-vec2(.23,.75)-orbit*vec2(.24,.21))*vec2(1.55,1.8));
                float b=bloom((p-vec2(.77,.25)+orbit.yx*vec2(.23,.21))*vec2(1.55,1.8));
                vec3 hue=mix(toneA,toneB,clamp(.1+.8*p.x+.34*(b-a),0.,1.));
                vec3 tint=mix(vec3(night?.03:.93),hue,.075+.32*max(a,b));
                return mix(sceneColor,tint,.71);
            }
            // Measure clockwise from the top, including the quarter-circle on a pill HUD.
            // Approximate its angle without per-fragment trigonometry.
            float perimeter(float depth){
                vec2 inset=max(params.xy*.5-max(depth,params.z),vec2(0.));
                vec2 corner=max(abs(centered)-inset,vec2(0.));
                float u=corner.x/max(.001,corner.x+corner.y);
                float arc=1.5707963*max(0.,params.z-depth);
                float distance=min(abs(centered.x),inset.x)+max(0.,inset.y-abs(centered.y))
                              +arc*mix(u,smoothstep(0.,1.,u),.36);
                float t=.25*distance/(inset.x+inset.y+arc);
                if(centered.y<0.)t=.5-t;
                return centered.x<0.?1.-t:t;
            }
            vec3 reflection(vec3 c,float depth,float width){
                float turn=perimeter(depth)-.08-params.w/6.2831853;
                float x=fract(2.*turn+.5)-.5;
                float tail=1.-smoothstep(0.,.34,abs(x+.075));
                float head=1.-smoothstep(0.,.116,abs(x));
                float glint=1.-smoothstep(0.,.045,abs(x));
                float across=smoothstep(.14,.36,abs(fract(turn+.5)-.5));
                vec3 hue=mix(toneA,toneB,across);
                // A dark bevel under the day glint and a lifted one at night keep
                // even white-on-white or black-on-black custom endpoints visible.
                float luma=dot(hue,vec3(.213,.715,.072));
                vec3 edge=night?mix(hue,vec3(1.),max(0.,.66-luma)):hue*(1.-.72*luma);
                float reach=1.-depth/width;
                float bevel=1.-smoothstep(0.,max(4.,min(width*.5,params.z*.7)),depth);
                float line=1.-smoothstep(0.,clamp(params.z*.16,2.,5.),depth);
                float glow=reach*reach*(.30*tail+.20*head)+bevel*(.07+.37*head);
                c=mix(c,edge,glow);
                return mix(c,mix(edge,vec3(1.),.8),line*(.16+.18*tail+.6*glint));
            }
            void main(){
                vec2 q=abs(centered)-params.xy*.5+params.z;
                float d=length(max(q,0.))+min(max(q.x,q.y),0.)-params.z;
                float aa=max(.6,fwidth(d)*.7);
                float coverage=1.-smoothstep(-aa,aa,d);
                // Only the lower-left subrectangle holds this frame. Never sample old edge pixels.
                vec4 t=min(taps,upper.xyxy);
                vec3 c=.25*(texture(scene,t.zw).rgb+texture(scene,t.xy).rgb+
                           texture(scene,t.zy).rgb+texture(scene,t.xw).rgb);
                c=pane(c,centered/params.xy+.5);
                float reach=min(params.y*.22,params.z*3.);
                if(-d<reach)c=reflection(c,max(0.,-d),reach);
                result=vec4(c,coverage*opacity);
            }
            """);
        program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);
        glLinkProgram(program);glDeleteShader(v);glDeleteShader(f);
        if(glGetProgrami(program,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(program));
        opacityUniform=glGetUniformLocation(program,"opacity");
        sceneWindow=glGetUniformLocation(program,"windowSize");
        parameters=glGetUniformLocation(program,"params");
        night=glGetUniformLocation(program,"night");
        toneA=glGetUniformLocation(program,"toneA");toneB=glGetUniformLocation(program,"toneB");
        vao=glGenVertexArrays();fbo=glGenFramebuffers();tex=glGenTextures();
    }
    // Menu and HUD share a Deck but retain different textures between redraws.
    private final java.awt.Rectangle r=new java.awt.Rectangle();
    private double designW,designH;
    private int radius;
    void capture(Deck deck){
        r.setBounds(deck.pane);designW=deck.designW;designH=deck.designH;radius=deck.radius;
    }
    private static void setTint(int location,int rgb){
        glUniform3f(location,((rgb>>>16)&255)/255f,((rgb>>>8)&255)/255f,(rgb&255)/255f);
    }
    void draw(Deck deck,int left,int top,int width,int height,float opacity){
        if(failed||deck==null||designW<=0||designH<=0)return;
        var win=MinecraftClient.getInstance().getWindow();
        double sx=win.getFramebufferWidth()/(double)win.getScaledWidth(),sy=win.getFramebufferHeight()/(double)win.getScaledHeight();
        int x=(int)Math.round((left+width*(double)r.x/designW)*sx);
        int y=win.getFramebufferHeight()-(int)Math.round((top+height*(double)(r.y+r.height)/designH)*sy);
        int rw=(int)Math.round((left+width*(double)(r.x+r.width)/designW)*sx)-x;
        int rh=win.getFramebufferHeight()-(int)Math.round((top+height*(double)r.y/designH)*sy)-y;
        if(rw<=0||rh<=0)return;
        int draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int active=glGetInteger(GL_ACTIVE_TEXTURE),before=glGetInteger(GL_CURRENT_PROGRAM),array=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        glActiveTexture(GL_TEXTURE0);int bound=glGetInteger(GL_TEXTURE_BINDING_2D);
        glGetIntegerv(GL_VIEWPORT,viewport);
        boolean depth=glIsEnabled(GL_DEPTH_TEST),scissor=glIsEnabled(GL_SCISSOR_TEST);
        try{
            if(program==0)init();
            glDisable(GL_DEPTH_TEST);glDisable(GL_SCISSOR_TEST);
            glBindTexture(GL_TEXTURE_2D,tex);
            glBindFramebuffer(GL_READ_FRAMEBUFFER,draw);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
            int div=deck.fast()?4:2;
            int w=Math.max(1,rw/div),h=Math.max(1,rh/div);
            // Reserve the outer canvas once. Opening and closing the island only change the blit.
            if(storageWidth<w||storageHeight<h){
                storageWidth=Math.max(storageWidth,Math.max(w,(int)Math.ceil(width*sx*1.06/div)));
                storageHeight=Math.max(storageHeight,Math.max(h,(int)Math.ceil(height*sy*1.06/div)));
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,storageWidth,storageHeight,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex,0);
                if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Glass FBO");
            }
            glBlitFramebuffer(x,y,x+rw,y+rh,0,0,w,h,GL_COLOR_BUFFER_BIT,GL_LINEAR);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
            glViewport(x,y,rw,rh);glUseProgram(program);glBindVertexArray(vao);
            glUniform1f(opacityUniform,opacity);
            float phase=deck.phase();
            glUniform1i(night,deck.night()?1:0);
            setTint(toneA,deck.ambient(false,phase));
            setTint(toneB,deck.ambient(true,phase));
            glUniform4f(sceneWindow,1f/storageWidth,1f/storageHeight,w,h);
            glUniform4f(parameters,rw,rh,(float)(radius*width*sx/designW),phase);
            glDrawArrays(GL_TRIANGLES,0,3);
        }catch(RuntimeException e){failed=true;System.err.println("EchoMusic glass fallback: "+e);}
        finally{
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
            glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);
            glUseProgram(before);glBindVertexArray(array);
            glBindTexture(GL_TEXTURE_2D,bound);glActiveTexture(active);
            if(depth)glEnable(GL_DEPTH_TEST);if(scissor)glEnable(GL_SCISSOR_TEST);
        }
    }
    void close(){
        if(program!=0){glDeleteProgram(program);glDeleteVertexArrays(vao);glDeleteTextures(tex);glDeleteFramebuffers(fbo);}
        storageWidth=storageHeight=program=vao=fbo=tex=0;
    }
}
