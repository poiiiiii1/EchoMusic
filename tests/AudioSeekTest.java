package cn.echo.fabric;

import java.nio.file.*;
import java.util.concurrent.*;

/** Model the output queue while the real decoders pause and resume. */
public final class AudioSeekTest {
    private record Frame(double position,int queued,int flushes){}
    private static final class Output implements Audio.Monitor {
        final Audio audio=new Audio();
        final BlockingQueue<Frame> frames=new LinkedBlockingQueue<>();
        int queued,flushes;
        public void flush(){queued=0;flushes++;}
        public void write(double position,int count){
            audio.sync((long)position,true);
            frames.add(new Frame(position,queued,flushes));
            queued+=count;
        }
        Frame next()throws Exception{
            Frame frame=frames.poll(3,TimeUnit.SECONDS);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(1);
            while(audio.playing&&System.nanoTime()<deadline)Thread.sleep(1);
            check(frame!=null&&audio.paused&&!audio.playing,"decoder did not pause after output");
            return frame;
        }
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void test(String format)throws Exception{
        Output out=new Output();
        Audio audio=out.audio;
        FutureTask<Void> decode=new FutureTask<>(()->{
            try(var in=Files.newInputStream(Path.of("build/fabric/tone."+format))){
                audio.decodeMedia(in,0,out,format);
            }
            return null;
        });
        Thread worker=new Thread(decode,"AudioSeekTest-"+format);
        worker.setDaemon(true);
        audio.sync(0,false);worker.start();
        try{
            check(out.next().flushes==0,"initial output");
            audio.sync(audio.target(),false);
            Frame resumed=out.next();
            check(resumed.queued>0&&resumed.flushes==0,"ordinary pause/resume discarded audio");
            audio.seek(1500,true);
            check(audio.paused&&audio.target()==1500,"seek must preserve pause");
            audio.sync(audio.target(),false);
            Frame jumped=out.next();
            check(jumped.queued==0&&jumped.flushes==1,format+" kept stale samples after seeking");
            check(jumped.position>=1100,"old position after seeking");
            audio.sync(audio.target(),false);
            Frame following=out.next();
            check(following.queued>0&&following.flushes==1,"normal sync flushed new samples");
        }finally{
            audio.stop();decode.get(3,TimeUnit.SECONDS);
        }
        System.out.println("PASS "+format+" paused seek and ordinary sync");
    }
    public static void main(String[] args)throws Exception{
        test("mp3");test("flac");
    }
}
