package cn.echo.fabric;
import static org.lwjgl.opengl.GL32C.*;
import net.minecraft.client.MinecraftClient;

/** Sample the live framebuffer at low resolution, without CPU readback. */
final class GlassRenderer {
    int program,vao,fbo,tex;
    private int storageWidth,storageHeight;
    boolean failed;
    int parameters,opacityUniform,sceneWindow,palette,toneA,toneB;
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
            out vec4 highlights;
            out vec3 light;
            flat out vec4 orbit;
            void main(){
                vec2 uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
                gl_Position=vec4(uv*2.-1.,0.,1.);
                vec2 at=uv*windowSize.zw;
                taps=vec4((at-.55)*windowSize.xy,(at+.55)*windowSize.xy);
                upper=(windowSize.zw-.5)*windowSize.xy;
                centered=(uv-.5)*params.xy;
                orbit=vec4(sin(params.w),cos(params.w),sin(params.w*2.),cos(params.w*2.));
                vec2 drift=.016*orbit.xy;
                highlights=vec4(uv-vec2(.18,.9)-drift,uv-vec2(.86,.22)+drift);
                light=mix(vec3(.28,.46,.92),vec3(.88,.96,1.),.5*(1.-uv.x+uv.y));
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
            in vec4 highlights;
            in vec3 light;
            flat in vec4 orbit;
            uniform int palette;
            uniform vec3 toneA,toneB;
            out vec4 result;
            float bloom(vec2 p){
                float w=max(0.,1.-dot(p,p));
                return w*w;
            }
            // The colour moves independently from the cached text and the live scene.
            vec3 prism(vec3 sceneColor,vec2 p){
                float violet=bloom((p-vec2(.21,.81)-orbit.xy*vec2(.25,.18))*vec2(1.44,1.65));
                float blush=bloom((p-vec2(.80,.12)+orbit.yx*vec2(.23,.22))*vec2(1.66,1.9));
                float ice=bloom((p-vec2(.87,.81)-orbit.zw*vec2(.14,.2))*vec2(1.8,1.5));
                float bend=p.x-.54-.22*orbit.x;
                float lane=p.y-.45-.28*orbit.y-bend*(.52+.32*orbit.z)-bend*bend*.84;
                float pearl=bloom(vec2(bend*.93,lane*3.6));
                vec3 hue=vec3(.21,.065,.54)+violet*vec3(.49,.18,.72)
                        +blush*vec3(.77,.24,.28)+ice*vec3(.01,.48,.58);
                if(palette>=3){
                    float across=clamp(.1+.8*p.x+.21*orbit.x+.26*(blush-violet)+.17*orbit.w*(2.*p.y-1.),0.,1.);
                    hue=mix(toneA,toneB,across)*(.66+.41*max(max(violet,ice),blush));
                }
                hue=mix(hue,vec3(1.,.97,1.),.64*pearl);
                if(palette==2||palette==4)hue=mix(hue,vec3(.97,.94,1.),.55);
                return mix(sceneColor,min(hue,vec3(1.)),.42+.30*max(max(violet,ice),max(blush,pearl)));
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
                vec3 rim=vec3(.92,.98,1.);
                if(palette!=0){
                    c=prism(c,centered/params.xy+.5);
                    // A thin rotating highlight gives the glass a visible light source even on dark terrain.
                    vec2 p=centered/params.xy;
                    float beam=clamp(.5+dot(p,orbit.zw),0.,1.);
                    rim=mix(palette>=3?mix(toneA,toneB,beam):vec3(.56,.34,1.),vec3(1.,.97,1.),beam);
                    float edge=max(0.,1.+d/max(5.,params.z*.68));
                    c=mix(c,rim,edge*edge*(.12+.33*beam));
                }else{
                    float glow=max(0.,1.-length(highlights.xy)*2.);
                    float blue=max(0.,1.-length(highlights.zw)*2.3);
                    c=mix(c,light,.13+.22*glow+.14*blue);
                }
                result=vec4(mix(c,rim,smoothstep(-1.6,0.,d)*.65),coverage*opacity);
            }
            """);
        program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);
        glLinkProgram(program);glDeleteShader(v);glDeleteShader(f);
        if(glGetProgrami(program,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(program));
        opacityUniform=glGetUniformLocation(program,"opacity");
        sceneWindow=glGetUniformLocation(program,"windowSize");
        parameters=glGetUniformLocation(program,"params");
        palette=glGetUniformLocation(program,"palette");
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
            int div=deck.fast()?3:2;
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
            int style=deck.violet()?(deck.night()?1:2)+(deck.lilac()?0:2):0;
            glUniform1i(palette,style);
            if(style>=3){
                setTint(toneA,deck.ambient(false,phase));
                setTint(toneB,deck.ambient(true,phase));
            }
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
