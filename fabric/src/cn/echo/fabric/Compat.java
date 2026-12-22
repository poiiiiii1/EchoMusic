package cn.echo.fabric;
import java.io.*;
final class Compat {
    static void background(Runnable r){
        Thread t=new Thread(r,"EchoMusic-audio");t.setDaemon(true);t.start();
    }
    static byte[] bytes(InputStream in,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream(Math.min(max,32768));
        byte[] b=new byte[8192];
        while(out.size()<max){
            int n=in.read(b,0,Math.min(b.length,max-out.size()));
            if(n<0)break;
            out.write(b,0,n);
        }
        return out.toByteArray();
    }
}
