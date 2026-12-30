package com.henry.assistant;

/** Bounded, in-memory 25 ms RMS envelope for TTS animation.
 *  Never stores or exposes speech audio. PCM16 from Android TTS is little-endian. */
final class SpeechEnvelope {
    private static final int LIMIT=800;
    private final float[] values=new float[LIMIT];
    private String id="";
    private int window,count,used;
    private double sum;
    synchronized void reset(String token,int sampleRate,int channels,boolean pcm16){
        id=token;count=used=0;sum=0;window=pcm16&&sampleRate>0&&channels>0?Math.max(1,sampleRate*channels/40):0;
    }
    synchronized void append(String token,byte[] pcm){
        if(!id.equals(token)||window==0||used>=LIMIT)return;
        for(int i=0;i+1<pcm.length&&used<LIMIT;i+=2){
            short s=(short)((pcm[i]&255)|(pcm[i+1]<<8));
            double f=s/32768.0;sum+=f*f;count++;
            if(count>=window){
                values[used++]=(float)Math.min(1.0,Math.sqrt(sum/count)*4.4);
                sum=0;count=0;
            }
        }
    }
    synchronized boolean hasData(String token){return id.equals(token)&&used>0;}
    synchronized float at(String token,long elapsedMs){
        if(!id.equals(token)||used==0)return -1;
        int n=(int)Math.max(0,elapsedMs/25);
        if(n>=used)return 0;
        return values[n];
    }
}
