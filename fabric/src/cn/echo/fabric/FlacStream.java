package cn.echo.fabric;

import java.io.*;
import javax.sound.sampled.*;
import org.jflac.FLACDecoder;
import org.jflac.metadata.StreamInfo;
import org.jflac.frame.Frame;
import org.jflac.util.ByteData;

/** One compressed frame at a time. Ignore pictures, comments and seek tables. */
final class FlacStream extends InputStream {
    private final FLACDecoder decoder;
    private ByteData block;
    private int at;
    private final int width,channels;
    private final long total;
    private long count;
    static AudioInputStream open(InputStream input)throws IOException{
        DataInputStream in=new DataInputStream(input);
        if(in.readInt()!=0x664c6143)throw new IOException("FLAC signature");
        int header=in.readInt();
        if((header&0x7fffffff)!=34)throw new IOException("FLAC STREAMINFO");
        byte[] info=new byte[42];
        info[0]=102;info[1]=76;info[2]=97;info[3]=67;info[4]=(byte)128;info[7]=34;
        in.readFully(info,8,34);
        int metadata=0;
        while(header>=0){
            header=in.readInt();
            int len=header&0xffffff;
            if((metadata+=len+4)>33554432)throw new IOException("FLAC metadata");
            while(len>0){int n=in.skipBytes(len);if(n==0){in.readByte();n=1;}len-=n;}
        }
        FLACDecoder decoder=new FLACDecoder(new SequenceInputStream(new ByteArrayInputStream(info),in));
        StreamInfo s=decoder.readStreamInfo();
        int bits=s.getBitsPerSample(),rate=s.getSampleRate();
        if((bits!=16&&bits!=24)||rate<8000||rate>384000||s.getChannels()>2)
            throw new IOException("FLAC format");
        return new AudioInputStream(new FlacStream(decoder,s),new AudioFormat(rate,bits,2,true,false),AudioSystem.NOT_SPECIFIED);
    }
    private FlacStream(FLACDecoder d,StreamInfo s){
        decoder=d;width=s.getBitsPerSample()/8;channels=s.getChannels();total=s.getTotalSamples();
    }
    public int read()throws IOException{throw new IOException("Read aligned PCM frames");}
    public int read(byte[] dest,int off,int len)throws IOException{
        if(len==0)return 0;
        if(block==null||at==block.getLen()){
            Frame frame=decoder.readNextFrame();
            if(frame==null){
                if(total>0&&count<total)throw new EOFException("Incomplete FLAC");
                return -1;
            }
            block=decoder.decodeFrame(frame,block);at=0;
            if(block.getLen()==0||decoder.getBadFrames()>2)throw new IOException("Invalid FLAC");
            count+=block.getLen()/(width*channels);
        }
        int n=Math.min(len/(2*width),(block.getLen()-at)/(channels*width));
        if(channels==2)System.arraycopy(block.getData(),at,dest,off,n*width*2);
        else for(int i=0;i<n*2;i++)System.arraycopy(block.getData(),at+i/2*width,dest,off+i*width,width);
        at+=n*channels*width;
        return n*2*width;
    }
}
