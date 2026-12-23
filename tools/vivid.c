/* EchoMusic AV3A pipe adapter. Expects an audio-only ISO BMFF stream on stdin.
 * Output is a little-endian sample rate followed by stereo signed 16-bit PCM. */
#include <stdio.h>
#include <stdint.h>
#include <string.h>
#include <fcntl.h>
#include <io.h>
#include "molan_av3a.h"

static uint32_t word(const uint8_t *b) {
    return ((uint32_t)b[0]<<24)|((uint32_t)b[1]<<16)|(b[2]<<8)|b[3];
}
static int16_t clamp(float v) { return v>32767?32767:v< -32768?-32768:(int16_t)v; }
int main(void) {
    _setmode(_fileno(stdin),_O_BINARY); _setmode(_fileno(stdout),_O_BINARY);
    uint8_t b[16384];
    uint32_t left;
    for(;;){
        if(fread(b,1,8,stdin)!=8)return 1;
        uint32_t size=word(b);
        int audio=!memcmp(b+4,"mdat",4);
        if(size==1){
            if(fread(b,1,8,stdin)!=8||word(b)!=0||word(b+4)<16)return 2;
            size=word(b+4)-8;
        }
        if(size<8||size>768u*1024*1024)return 3;
        left=size-8;
        if(audio)break;
        while(left){
            size_t n=left>sizeof(b)?sizeof(b):left;
            if(fread(b,1,n,stdin)!=n)return 4;
            left-=n;
        }
    }
    molan_av3a *dec=molan_av3a_new();
    if(!dec)return 5;
    int16_t pcm[MOLAN_AV3A_MAX_PCM_BYTES/2],out[2048];
    uint32_t rate=0;
    size_t n=0;
    while(left||n){
        if(n<MOLAN_AV3A_MAX_ES_BYTES&&left){
            size_t r=sizeof(b)-n;
            if(r>left)r=left;
            if(fread(b+n,1,r,stdin)!=r)return 6;
            left-=r;n+=r;
        }
        size_t used=0,bytes=0;
        if(molan_av3a_decode(dec,b,n,pcm,sizeof(pcm),&used,&bytes)!=MOLAN_AV3A_OK||!used||used>n)return 7;
        memmove(b,b+used,n-used);n-=used;
        molan_av3a_frame_info info;
        if(molan_av3a_get_frame_info(dec,&info)!=MOLAN_AV3A_OK||info.frame_samples>1024||info.frame_samples<=0)return 8;
        if(!rate){rate=info.sample_rate;fwrite(&rate,4,1,stdout);}
        int ch=info.channels;
        if(ch<=0||ch>16||bytes!=info.frame_samples*ch*2u||rate!=info.sample_rate)return 9;
        for(int i=0;i<info.frame_samples;i++){
            const int16_t *p=pcm+i*ch;
            float l=p[0],r=p[ch==1?0:1];
            if(ch>=3){
                float center=.707f*p[2];
                l+=center;r+=center;
                for(int j=4;j+1<ch;j+=2){l+=.42f*p[j];r+=.42f*p[j+1];}
                l*=.56f;r*=.56f;
            }
            out[2*i]=clamp(l);out[2*i+1]=clamp(r);
        }
        if(fwrite(out,4,info.frame_samples,stdout)!=(size_t)info.frame_samples)break;
    }
    molan_av3a_free(dec);
    return 0;
}
