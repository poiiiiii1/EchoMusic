package cn.echo.fabric;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.*;
import javax.sound.sampled.*;
import javazoom.jl.decoder.*;

// A single track owns one decoder. The reader downloads compressed audio independently
// so a long pause cannot stall a half-open HTTP stream. No audio files are saved.
final class Audio {
    volatile float volume=.54f;
    volatile boolean paused;
    volatile String error="";
    volatile boolean playing;
    private volatile int epoch;
    private volatile SourceDataLine line;
    private volatile InputStream source;
    private volatile long offset,anchor;
    private static long now(){return System.nanoTime()/1000000;}
    void sync(long ms,boolean pause){
        offset=ms;anchor=now();paused=pause;
    }
    long target(){return offset+(paused?0:Math.max(0,now()-anchor));}
    void stop(){
        ++epoch;
        InputStream old=source;source=null;
        SourceDataLine previous=line;line=null;
        playing=false;error="";
        if(old!=null || previous!=null)Compat.background(()->{
            if(previous!=null){previous.stop();previous.flush();previous.close();}
            if(old!=null)try{old.close();}catch(IOException ignored){}
        });
    }
    static InputStream open(String value,int maxBytes)throws IOException{
        URI u=URI.create(value);
        String host=u.getHost();
        if(!"https".equalsIgnoreCase(u.getScheme()) || host==null || u.getPort()!=-1 || u.getUserInfo()!=null ||
           !(host.endsWith(".music.126.net")||host.endsWith(".music.163.com")))throw new IOException("Invalid host");
        HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent","EchoMusic/2.0");
        if(c.getResponseCode()!=200||c.getContentLengthLong()>maxBytes){c.disconnect();throw new IOException("Unavailable");}
        return c.getInputStream();
    }
    void play(String url){
        stop();int token=epoch;
        Compat.background(()->{
            try(InputStream in=open(url,44*1024*1024)){
                if(token!=epoch)return;
                source=in;
                Ahead ahead=new Ahead();
                Compat.background(()->ahead.feed(in,()->epoch==token));
                decode(ahead,token,null);
            }catch(Exception e){
                if(epoch==token)error=e instanceof LineUnavailableException?"音频设备不可用，请检查默认输出":"音频连接中断，请点重新同步";
            }finally{if(epoch==token){playing=false;source=null;}}
        });
    }
    interface Monitor {void write(double position,int count)throws Exception;}
    // Monitor is only used in the headless decoder test, in place of an audio device.
    void decode(InputStream in,int token,Monitor monitor)throws Exception{
        Bitstream stream=new Bitstream(new BufferedInputStream(in,65536));
        Decoder decoder=new Decoder();SourceDataLine out=null;
        byte[] pcm=new byte[9216];
        double cursor=0;boolean held=false;
        try {
            while(epoch==token){
                if(paused){
                    if(!held && out!=null)out.stop();
                    held=true;playing=false;Thread.sleep(18);continue;
                }
                if(held){if(out!=null)out.start();held=false;}
                long at=target();
                if(cursor-at>180){Thread.sleep(15);continue;}
                Header h=stream.readFrame();
                if(h==null){if(cursor<200)throw new IOException();break;}
                try{
                    double frame=h.ms_per_frame();
                    if(cursor+frame<at-280){cursor+=frame;continue;}
                    SampleBuffer data=(SampleBuffer)decoder.decodeFrame(h,stream);
                    int n=data.getBufferLength();
                    if(n<=0){cursor+=frame;continue;}
                    if(out==null&&monitor==null){
                        AudioFormat fmt=new AudioFormat(data.getSampleFrequency(),16,data.getChannelCount(),true,false);
                        out=AudioSystem.getSourceDataLine(fmt);
                        out.open(fmt,(int)(fmt.getFrameRate()/10)*fmt.getFrameSize());
                        if(epoch!=token)return;
                        line=out;out.start();
                    }
                    short[] samples=data.getBuffer();
                    float gain=volume;
                    for(int i=0;i<n;i++){
                        int v=(int)(samples[i]*gain);
                        pcm[i*2]=(byte)v;pcm[i*2+1]=(byte)(v>>8);
                    }
                    if(epoch!=token)return;
                    playing=true;
                    if(monitor!=null)monitor.write(cursor,n);else out.write(pcm,0,n*2);
                    cursor+=1000d*n/data.getChannelCount()/data.getSampleFrequency();
                }finally{stream.closeFrame();}
            }
            if(out!=null&&token==epoch&&!paused)out.drain();
        }finally{
            if(out!=null)out.close();
            if(epoch==token){line=null;playing=false;}
            stream.close();
        }
    }
    private static final class Ahead extends InputStream {
        final ArrayDeque<byte[]> queue=new ArrayDeque<>();
        boolean done,bad;int head;
        void feed(InputStream in,BooleanSupplier current){
            boolean failed=false;
            try{
                int sum=0;
                while(current.getAsBoolean()){
                    byte[] b=Compat.bytes(in,32768);
                    if(b.length==0)break;
                    if((sum+=b.length)>44*1024*1024)throw new IOException();
                    synchronized(this){queue.addLast(b);notifyAll();}
                }
            }catch(IOException ex){failed=true;}
            finally{synchronized(this){bad=failed;done=true;notifyAll();}}
        }
        public synchronized int read(byte[] dest,int off,int len)throws IOException{
            if(len==0)return 0;
            while(queue.isEmpty()&&!done)try{wait();}catch(InterruptedException e){throw new InterruptedIOException();}
            if(queue.isEmpty()){if(bad)throw new IOException();return -1;}
            byte[] first=queue.getFirst();
            int n=Math.min(len,first.length-head);
            System.arraycopy(first,head,dest,off,n);head+=n;
            if(head==first.length){head=0;queue.removeFirst();}
            return n;
        }
        public int read()throws IOException{byte[] b=new byte[1];return read(b,0,1)<0?-1:b[0]&255;}
    }
}
