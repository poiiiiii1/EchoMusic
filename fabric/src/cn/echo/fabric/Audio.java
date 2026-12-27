package cn.echo.fabric;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import javax.sound.sampled.*;
import javazoom.jl.decoder.*;

// A single track owns one decoder. The reader downloads compressed audio independently
// so a long pause cannot stall a half-open HTTP stream.
final class Audio {
    volatile float level;
    volatile Settings settings=new Settings();
    volatile String signal="";
    volatile long duration;
    volatile float volume=.54f;
    volatile boolean paused;
    volatile String error="";
    volatile boolean playing;
    private volatile int epoch;
    private volatile int seekVersion;
    private volatile SourceDataLine line;
    private volatile InputStream source;
    private volatile Process decoderProcess;
    private volatile long offset,anchor;
    private static long now(){return System.nanoTime()/1000000;}
    private static final String FFMPEG=locateDecoder();
    static boolean externalDecoder(){return FFMPEG!=null;}
    private static String locateDecoder(){
        String custom=System.getenv("ECHOMUSIC_FFMPEG"),local=System.getenv("LOCALAPPDATA");
        if(custom!=null&&Files.isRegularFile(Paths.get(custom)))return Paths.get(custom).toAbsolutePath().toString();
        if(local!=null){
            Path file=Paths.get(local,"EchoMusic","ffmpeg","bin","ffmpeg.exe");
            if(Files.isRegularFile(file))return file.toString();
        }
        String path=System.getenv("PATH");
        if(path!=null)for(String dir:path.split(java.util.regex.Pattern.quote(File.pathSeparator))){
            if(dir.isEmpty())continue;
            try{
                Path file=Paths.get(dir,"ffmpeg");
                if(Files.isRegularFile(file)&&Files.isExecutable(file))return file.toAbsolutePath().toString();
                Path exe=Paths.get(dir,"ffmpeg.exe");
                if(Files.isRegularFile(exe)&&Files.isExecutable(exe))return exe.toAbsolutePath().toString();
            }catch(InvalidPathException ignored){}
        }
        return null;
    }
    void sync(long ms,boolean pause){
        offset=ms;anchor=now();paused=pause;
    }
    // The decoder owns the output queue. Discard it before restarting a paused line.
    void seek(long ms,boolean pause){sync(ms,pause);seekVersion++;}
    long target(){return offset+(paused?0:Math.max(0,now()-anchor));}
    void stop(){
        ++epoch;
        InputStream old=source;source=null;
        SourceDataLine previous=line;line=null;
        Process process=decoderProcess;decoderProcess=null;
        playing=false;level=0;error="";signal="";
        if(old!=null || previous!=null || process!=null)Compat.background(()->{
            if(process!=null)process.destroyForcibly();
            if(previous!=null){previous.stop();previous.flush();previous.close();}
            if(old!=null)try{old.close();}catch(IOException ignored){}
        });
    }
    static InputStream open(String value,int maxBytes)throws IOException{
        URI uri=URI.create(value);
        for(int redirects=0;redirects<=3;redirects++){
            if(!trusted(uri))throw new IOException("Invalid media host");
            HttpURLConnection connection=(HttpURLConnection)uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(7000);connection.setReadTimeout(12000);
            connection.setRequestProperty("User-Agent","EchoMusic");
            try{
                int status=connection.getResponseCode();
                String target=connection.getHeaderField("Location");
                if(status>=300&&status<400&&target!=null){
                    uri=uri.resolve(target);connection.disconnect();continue;
                }
                if(status!=200||connection.getContentLengthLong()>maxBytes)throw new IOException("Unavailable audio or image");
                return new FilterInputStream(connection.getInputStream()){
                    @Override public void close()throws IOException{
                        try{super.close();}finally{connection.disconnect();}
                    }
                };
            }catch(IOException|RuntimeException e){
                connection.disconnect();throw e;
            }
        }
        throw new IOException("Too many redirects");
    }
    private static boolean trusted(URI u){
        String host=u.getHost();
        return "https".equalsIgnoreCase(u.getScheme())&&host!=null&&(u.getPort()==-1||u.getPort()==443)&&u.getUserInfo()==null&&
            (host.endsWith(".music.126.net")||host.endsWith(".music.163.com"));
    }
    void play(String url,String format){
        stop();int token=epoch;
        int maximum=768*1024*1024;
        Compat.background(()->{
            try(InputStream in=open(url,maximum)){
                if(token!=epoch)return;
                source=in;
                Ahead ahead=new Ahead(maximum);
                Compat.background(()->ahead.feed(in,()->epoch==token));
                try{decodeMedia(ahead,token,null,format);}
                finally{ahead.cancel();}
                if(epoch==token&&duration>0&&target()+2500<duration)
                    throw new EOFException("Truncated stream");
            }catch(Exception e){
                if(epoch==token)error=e instanceof LineUnavailableException?Words.get("deviceError",settings.language):e instanceof UnsupportedAudioFileException?Words.get("codecError",settings.language):e instanceof EOFException?Words.get("truncated",settings.language):signal.isEmpty()?Words.get("decodeError",settings.language):Words.get("readError",settings.language);
            }finally{if(epoch==token){playing=false;source=null;}}
        });
    }
    // Container metadata is occasionally missing or misleading. Check the actual stream header.
    void decodeMedia(InputStream compressed,int token,Monitor monitor,String format)throws Exception{
        BufferedInputStream in=new BufferedInputStream(compressed,65536);
        in.mark(16);
        byte[] head=Compat.bytes(in,12);in.reset();
        String magic=new String(head,java.nio.charset.StandardCharsets.ISO_8859_1);
        if("av3a".equals(format)){
            String local=System.getenv("LOCALAPPDATA");
            Path vivid=local==null?null:Paths.get(local,"EchoMusic","vivid","echo-vivid.exe");
            if(vivid==null||!Files.isRegularFile(vivid))throw new UnsupportedAudioFileException("AV3A");
            pipe(in,token,monitor,new ProcessBuilder(vivid.toString()).start(),null,true);
        }else if(magic.startsWith("fLaC")){
            try(AudioInputStream pcm=FlacStream.open(in)){render(pcm,token,monitor,"FLAC");}
        }else if(magic.startsWith("RIFF")){
            try(AudioInputStream pcm=AudioSystem.getAudioInputStream(in)){render(pcm,token,monitor,"WAV");}
        }else if(magic.startsWith("ftyp",4)||"m4a".equals(format)||"mp4".equals(format)){
            Path file=Files.createTempFile("echo-aac-", ".m4a");
            try{
                try(OutputStream out=Files.newOutputStream(file)){
                    byte[] buf=new byte[32768];int n;long size=0;
                    while(epoch==token&&(n=in.read(buf))>=0){
                        if((size+=n)>268435456)throw new IOException("Container too large");
                        out.write(buf,0,n);
                    }
                }
                if(epoch!=token)return;
                try(AudioInputStream pcm=new net.sourceforge.jaad.spi.javasound.AACAudioFileReader().getAudioInputStream(file.toFile())){
                    render(pcm,token,monitor,"AAC");
                }catch(UnsupportedAudioFileException|IOException|RuntimeException invalid){
                    if(FFMPEG==null||!signal.isEmpty())throw invalid;
                    try(InputStream bytes=Files.newInputStream(file)){decodeExternal(bytes,token,monitor,true);}
                }
            }finally{Files.deleteIfExists(file);}
        }else if("aac".equals(format)||(head.length>1&&head[0]==-1&&(head[1]&246)==240)){
            try(AudioInputStream pcm=new net.sourceforge.jaad.spi.javasound.AACAudioFileReader().getAudioInputStream(in)){
                render(pcm,token,monitor,"AAC");
            }
        }else if(magic.startsWith("ID3")||"mp3".equals(format)||format.isEmpty()||
                 (head.length>1&&head[0]==-1&&(head[1]&224)==224)){
            decode(in,token,monitor);
        }else if(FFMPEG!=null)decodeExternal(in,token,monitor);
        else throw new UnsupportedAudioFileException();
    }
    interface Monitor {
        void write(double position,int count)throws Exception;
        default void flush(){}
    }
    private static void flush(SourceDataLine out,Monitor monitor){
        if(out!=null)out.flush();
        if(monitor!=null)monitor.flush();
    }
    void decodeExternal(InputStream compressed,int token,Monitor monitor)throws Exception{
        decodeExternal(compressed,token,monitor,false);
    }
    void decodeExternal(InputStream compressed,int token,Monitor monitor,boolean seekable)throws Exception{
        if(FFMPEG==null)throw new IOException("FFmpeg is unavailable");
        // Network I/O stays in open(), so the decoder sees only the authorized media bytes.
        List<String> args=new ArrayList<>(Arrays.asList(FFMPEG,"-hide_banner","-loglevel","error","-protocol_whitelist",
            seekable?"pipe,cache":"pipe"));
        if(seekable)Collections.addAll(args,"-read_ahead_limit","-1");
        Collections.addAll(args,"-i",seekable?"cache:pipe:0":"pipe:0","-vn","-sn","-dn","-ac","2","-c:a","pcm_s24le","-f","wav","pipe:1");
        Path scratch=seekable?Files.createTempDirectory("echomusic-decoder-"):null;
        Process process;
        try{
            ProcessBuilder builder=new ProcessBuilder(args);
            if(scratch!=null)builder.directory(scratch.toFile());
            process=builder.start();
        }catch(IOException|RuntimeException e){
            removeDecoderCache(scratch);throw e;
        }
        pipe(compressed,token,monitor,process,scratch,false);
    }
    private void pipe(InputStream compressed,int token,Monitor monitor,Process process,Path scratch,boolean vivid)throws Exception{
        if(epoch!=token){closeDecoder(process,scratch);return;}
        decoderProcess=process;
        Compat.background(()->{
            try(InputStream errors=process.getErrorStream()){byte[] b=new byte[1024];while(errors.read(b)>=0){}}
            catch(IOException ignored){}
        });
        Compat.background(()->{
            try(OutputStream input=process.getOutputStream()){
                byte[] b=new byte[32768];int n;
                while(epoch==token&&(n=compressed.read(b))>=0)input.write(b,0,n);
            }catch(IOException ignored){}
        });
        try(DataInputStream raw=new DataInputStream(new BufferedInputStream(process.getInputStream()))){
            if(vivid){
                int rate=Integer.reverseBytes(raw.readInt());
                if(rate<8000||rate>192000)throw new UnsupportedAudioFileException("AV3A rate");
                try(AudioInputStream decoded=new AudioInputStream(raw,new AudioFormat(rate,16,2,true,false),AudioSystem.NOT_SPECIFIED)){
                    render(decoded,token,monitor,"AV3A");
                }
            }else try(AudioInputStream decoded=AudioSystem.getAudioInputStream(raw)){
                render(decoded,token,monitor,"FFmpeg");
            }
        }finally{
            closeDecoder(process,scratch);
            if(epoch==token)decoderProcess=null;
        }
    }
    private void render(AudioInputStream decoded,int token,Monitor monitor,String codec)throws Exception{
        SourceDataLine output=null;
        try{
            AudioFormat format=decoded.getFormat();
            AudioInputStream pcm=decoded;
            if(format.isBigEndian()||format.getChannels()!=2||format.getSampleSizeInBits()!=24&&format.getSampleSizeInBits()!=16){
                format=new AudioFormat(format.getSampleRate(),16,2,true,false);
                pcm=AudioSystem.getAudioInputStream(format,pcm);
            }
            boolean started=false;
            if(monitor==null){
                output=openLine(format);
                if(output==null){
                    format=new AudioFormat(format.getSampleRate(),16,2,true,false);
                    pcm=AudioSystem.getAudioInputStream(format,pcm);
                    output=openLine(format);
                    if(output==null){
                        format=new AudioFormat(48000,16,2,true,false);
                        pcm=AudioSystem.getAudioInputStream(format,pcm);
                        output=openLine(format);
                    }
                }
                if(output==null)throw new LineUnavailableException("Unsupported output formats");
                if(epoch!=token)return;
                line=output;
            }
            int sampleBytes=format.getSampleSizeInBits()/8;
            int frameSize=format.getFrameSize();
            int rate=(int)format.getSampleRate();
            if((sampleBytes!=2&&sampleBytes!=3)||frameSize!=2*sampleBytes||rate<=0)throw new IOException("Unsupported PCM frame format");
            SoundStage dsp=new SoundStage(rate);
            if(epoch==token)signal=codec+"   "+rate+" Hz  /  "+sampleBytes*8+" bit";
            byte[] buf=new byte[Math.max(frameSize,rate/50*frameSize)];
            double cursor=0;
            boolean held=false;
            int seen=seekVersion;
            while(epoch==token){
                if(paused){
                    if(!held&&output!=null)output.stop();
                    held=true;playing=false;Thread.sleep(18);continue;
                }
                if(seen!=seekVersion){
                    seen=seekVersion;flush(output,monitor);dsp=new SoundStage(rate);
                }
                if(held){if(output!=null&&started)output.start();held=false;}
                long at=target();
                if(cursor-at>150){Thread.sleep(15);continue;}
                int n=pcm.read(buf);
                if(n<0)break;
                double duration=1000d*n/frameSize/rate;
                if(cursor+duration>=at-250){
                    if(output!=null&&!started){
                        if(epoch!=token)return;
                        output.start();started=true;
                    }
                    float gain=volume;
                    double power=0;
                    for(int i=0;i<n;i+=sampleBytes){
                        int sample=sampleBytes==3?(buf[i]&255)|((buf[i+1]&255)<<8)|(buf[i+2]<<16):
                            (buf[i]&255)|(buf[i+1]<<8);
                        double amplitude=sample/(sampleBytes==3?8388608d:32768d);
                        power+=amplitude*amplitude;
                        int scaled=(int)(sample*gain);
                        buf[i]=(byte)scaled;buf[i+1]=(byte)(scaled>>8);
                        if(sampleBytes==3)buf[i+2]=(byte)(scaled>>16);
                    }
                    dsp.process(buf,n,sampleBytes,settings);
                    level=(float)Math.min(1,Math.sqrt(power*sampleBytes/Math.max(1,n))*4);
                    playing=true;
                    if(monitor!=null)monitor.write(cursor,n);else output.write(buf,0,n);
                }
                cursor+=duration;
            }
            if(epoch==token&&cursor<160)throw new IOException("Decoder returned no PCM");
            if(output!=null&&epoch==token&&!paused)output.drain();
        }finally{
            if(output!=null)output.close();
            if(epoch==token){line=null;playing=false;}
        }
    }
    private static void closeDecoder(Process process,Path scratch){
        process.destroyForcibly();
        if(scratch==null)return;
        try{process.waitFor(800,java.util.concurrent.TimeUnit.MILLISECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        removeDecoderCache(scratch);
    }
    private static void removeDecoderCache(Path scratch){
        if(scratch==null)return;
        try(DirectoryStream<Path> files=Files.newDirectoryStream(scratch,"ffcache*")){
            for(Path file:files)Files.deleteIfExists(file);
        }catch(IOException ignored){}
        try{Files.deleteIfExists(scratch);}
        catch(IOException ignored){scratch.toFile().deleteOnExit();}
    }
    private static SourceDataLine openLine(AudioFormat format){
        SourceDataLine output=null;
        try{
            output=AudioSystem.getSourceDataLine(format);
            output.open(format,(int)(format.getSampleRate()/10)*format.getFrameSize());
            return output;
        }catch(LineUnavailableException|IllegalArgumentException unavailable){
            if(output!=null)output.close();
            return null;
        }
    }
    // Monitor is only used in the headless decoder test, in place of an audio device.
    void decode(InputStream in,int token,Monitor monitor)throws Exception{
        Bitstream stream=new Bitstream(new BufferedInputStream(in,65536));
        Decoder decoder=new Decoder();SourceDataLine out=null;
        byte[] pcm=new byte[9216];SoundStage dsp=null;
        double cursor=0;boolean held=false;
        int seen=seekVersion;
        try {
            while(epoch==token){
                if(paused){
                    if(!held && out!=null)out.stop();
                    held=true;playing=false;Thread.sleep(18);continue;
                }
                if(seen!=seekVersion){
                    seen=seekVersion;flush(out,monitor);dsp=null;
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
                    double power=0;
                    for(int i=0;i<n;i++){
                        power+=(double)samples[i]*samples[i];
                        int v=(int)(samples[i]*gain);
                        pcm[i*2]=(byte)v;pcm[i*2+1]=(byte)(v>>8);
                    }
                    if(epoch!=token)return;
                    if(dsp==null){
                        dsp=new SoundStage(data.getSampleFrequency());
                        signal="MP3   "+data.getSampleFrequency()+" Hz  /  16 bit";
                    }
                    if(data.getChannelCount()==2)dsp.process(pcm,n*2,2,settings);
                    level=(float)Math.min(1,Math.sqrt(power/n)/8192d);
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
        final int maximum;
        boolean done,bad,cancelled;int head;
        synchronized void cancel(){cancelled=true;queue.clear();notifyAll();}
        Ahead(int maximum){this.maximum=maximum;}
        void feed(InputStream in,BooleanSupplier current){
            boolean failed=false;
            try{
                int sum=0;
                while(current.getAsBoolean()){
                    byte[] b=Compat.bytes(in,32768);
                    if(b.length==0)break;
                    if((sum+=b.length)>maximum)throw new IOException();
                    synchronized(this){
                        while(queue.size()>=256&&!cancelled&&current.getAsBoolean()){
                            try{wait(250);}catch(InterruptedException e){return;}
                        }
                        if(cancelled||!current.getAsBoolean())return;
                        queue.addLast(b);notifyAll();
                    }
                }
            }catch(IOException ex){failed=true;}
            finally{synchronized(this){bad=failed;done=true;notifyAll();}}
        }
        public synchronized int read(byte[] dest,int off,int len)throws IOException{
            if(len==0)return 0;
            while(queue.isEmpty()&&!done&&!cancelled)try{wait();}catch(InterruptedException e){throw new InterruptedIOException();}
            if(queue.isEmpty()){if(bad)throw new IOException();return -1;}
            byte[] first=queue.getFirst();
            int n=Math.min(len,first.length-head);
            System.arraycopy(first,head,dest,off,n);head+=n;
            if(head==first.length){head=0;queue.removeFirst();notifyAll();}
            return n;
        }
        public int read()throws IOException{byte[] b=new byte[1];return read(b,0,1)<0?-1:b[0]&255;}
    }
}
