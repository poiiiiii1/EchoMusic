package cn.echo.fabric;
import static org.lwjgl.opengl.GL32C.*;
import net.minecraft.client.MinecraftClient;

/** Sample the live framebuffer at low resolution, without CPU readback. */
final class GlassRenderer {
    int program,vao,fbo,tex,w,h;
    boolean failed;
    long lastCapture;
    int shader(int type,String src){
        int id=glCreateShader(type);glShaderSource(id,src);glCompileShader(id);
        if(glGetShaderi(id,GL_COMPILE_STATUS)==0)throw new IllegalStateException(glGetShaderInfoLog(id));
        return id;
    }
    void init(){
        int v=shader(GL_VERTEX_SHADER,"""
            #version 150
            out vec2 uv;
            void main(){
                uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
                gl_Position=vec4(uv*2.-1.,0.,1.);
            }
            """);
        int f=shader(GL_FRAGMENT_SHADER,"""
            #version 150
            uniform sampler2D scene;
            uniform vec4 params;
            in vec2 uv;
            out vec4 result;
            void main(){
                vec2 q=abs((uv-.5)*params.xy)-params.xy*.5+params.z;
                float d=length(max(q,0.))+min(max(q.x,q.y),0.)-params.z;
                if(d>0.)discard;
                vec2 p=uv+(.5-uv)*.04*smoothstep(-12.,0.,d);
                vec2 stepSize=1.32/vec2(textureSize(scene,0));
                vec3 c=vec3(0.);
                for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
                    c+=texture(scene,p+vec2(i,j)*stepSize).rgb*float((2-abs(i))*(2-abs(j)));
                vec2 drift=.016*vec2(sin(params.w),cos(params.w*.83));
                float glow=max(0.,1.-length(uv-vec2(.18,.9)-drift)*2.);
                float blue=max(0.,1.-length(uv-vec2(.86,.22)+drift)*2.3);
                vec3 light=mix(vec3(.28,.46,.92),vec3(.88,.96,1.),.5*(1.-uv.x+uv.y));
                c=mix(c/16.,light,.13+.22*glow+.14*blue);
                result=vec4(mix(c,vec3(.92,.98,1.),smoothstep(-1.6,0.,d)*.75),1.);
            }
            """);
        program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);
        glLinkProgram(program);glDeleteShader(v);glDeleteShader(f);
        if(glGetProgrami(program,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(program));
        vao=glGenVertexArrays();fbo=glGenFramebuffers();tex=glGenTextures();
    }
    void draw(Deck deck,int left,int top,int width,int height){
        if(failed||deck==null)return;
        var win=MinecraftClient.getInstance().getWindow();
        double sx=win.getFramebufferWidth()/(double)win.getScaledWidth(),sy=win.getFramebufferHeight()/(double)win.getScaledHeight();
        var r=deck.pane;
        int x=(int)Math.round((left+width*r.x/deck.designW)*sx);
        int y=win.getFramebufferHeight()-(int)Math.round((top+height*(r.y+r.height)/deck.designH)*sy);
        int rw=(int)Math.round(width*r.width/deck.designW*sx),rh=(int)Math.round(height*r.height/deck.designH*sy);
        if(rw<=0||rh<=0)return;
        int draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int active=glGetInteger(GL_ACTIVE_TEXTURE),before=glGetInteger(GL_CURRENT_PROGRAM),array=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        glActiveTexture(GL_TEXTURE0);int bound=glGetInteger(GL_TEXTURE_BINDING_2D);
        int[] viewport=new int[4];glGetIntegerv(GL_VIEWPORT,viewport);
        boolean depth=glIsEnabled(GL_DEPTH_TEST),scissor=glIsEnabled(GL_SCISSOR_TEST);
        try{
            if(program==0)init();
            glDisable(GL_DEPTH_TEST);glDisable(GL_SCISSOR_TEST);
            glBindTexture(GL_TEXTURE_2D,tex);
            glBindFramebuffer(GL_READ_FRAMEBUFFER,draw);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
            int div=deck.fast()?14:7;
            if(w!=rw/div||h!=rh/div){
                lastCapture=0;
                w=Math.max(1,rw/div);h=Math.max(1,rh/div);
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex,0);
                if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Glass FBO");
            }
            long now=PlayerModel.now();
            if(lastCapture==0||now-lastCapture>=deck.glassInterval()){
                glBlitFramebuffer(x,y,x+rw,y+rh,0,0,w,h,GL_COLOR_BUFFER_BIT,GL_LINEAR);
                lastCapture=now;
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
            glViewport(x,y,rw,rh);glUseProgram(program);glBindVertexArray(vao);
            glUniform4f(glGetUniformLocation(program,"params"),rw,rh,(float)(deck.radius*width*sx/deck.designW),deck.phase());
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
        w=h=program=vao=fbo=tex=0;
    }
}
