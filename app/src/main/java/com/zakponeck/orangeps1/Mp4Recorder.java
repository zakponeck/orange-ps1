package com.zakponeck.orangeps1;
import android.graphics.Bitmap;
import android.media.*;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.*;
// MP4 (H.264) desde bitmaps, 480x360 a 20 fps, sin audio.
public class Mp4Recorder {
    public static final int W=480,H=360,FPS=20;
    final BlockingQueue<Bitmap> queue=new ArrayBlockingQueue<>(24);
    volatile boolean stop=false; Thread thread; final File out; String error=null;
    public Mp4Recorder(File out){ this.out=out; }
    public void start(){ thread=new Thread(this::run); thread.start(); }
    public void offer(Bitmap b){ if(!queue.offer(b)) b.recycle(); }
    public String finish(){ stop=true; try{thread.join(15000);}catch(Exception e){} return error; }
    void run(){ MediaCodec codec=null; MediaMuxer muxer=null; int track=-1; boolean muxStarted=false;
        try{
            MediaFormat fmt=MediaFormat.createVideoFormat("video/avc",W,H);
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE,1500000);
            fmt.setInteger(MediaFormat.KEY_FRAME_RATE,FPS);
            fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,2);
            codec=MediaCodec.createEncoderByType("video/avc"); codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start();
            muxer=new MediaMuxer(out.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            long frame=0; boolean inputDone=false, outputDone=false;
            int[] px=new int[W*H]; byte[] yuv=new byte[W*H*3/2];
            while(!outputDone){
                if(!inputDone){
                    int inIdx=codec.dequeueInputBuffer(10000);
                    if(inIdx>=0){ ByteBuffer buf=codec.getInputBuffer(inIdx); buf.clear();
                        Bitmap b=queue.poll(200,TimeUnit.MILLISECONDS);
                        if(b==null&&stop){ codec.queueInputBuffer(inIdx,0,0,frame*1000000/FPS,MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone=true; }
                        else if(b!=null){ toYuv(b,px,yuv); b.recycle(); buf.put(yuv);
                            codec.queueInputBuffer(inIdx,0,yuv.length,frame*1000000/FPS,0); frame++; }
                        else codec.queueInputBuffer(inIdx,0,0,frame*1000000/FPS,0);
                    }
                }
                int outIdx=codec.dequeueOutputBuffer(info,10000);
                if(outIdx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){ track=muxer.addTrack(codec.getOutputFormat()); muxer.start(); muxStarted=true; }
                else if(outIdx>=0){ ByteBuffer buf=codec.getOutputBuffer(outIdx);
                    if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0&&info.size>0&&muxStarted){
                        buf.position(info.offset); buf.limit(info.offset+info.size); muxer.writeSampleData(track,buf,info); }
                    codec.releaseOutputBuffer(outIdx,false);
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0) outputDone=true; }
            }
        }catch(Exception e){ error=e.getMessage(); }
        finally{ try{if(codec!=null){codec.stop();codec.release();}}catch(Exception e){}
            try{if(muxer!=null){if(muxStarted)muxer.stop(); muxer.release();}}catch(Exception e){} }
    }
    static void toYuv(Bitmap b,int[] px,byte[] yuv){
        b.getPixels(px,0,W,0,0,W,H); int ySize=W*H;
        for(int j=0;j<H;j++) for(int i=0;i<W;i++){ int c=px[j*W+i];
            int r=(c>>16)&255,g=(c>>8)&255,bl=c&255;
            int y=((66*r+129*g+25*bl+128)>>8)+16;
            yuv[j*W+i]=(byte)Math.max(0,Math.min(255,y));
            if(j%2==0&&i%2==0){ int u=((-38*r-74*g+112*bl+128)>>8)+128;
                int v=((112*r-94*g-18*bl+128)>>8)+128;
                int idx=ySize+(j/2)*W+i;
                yuv[idx]=(byte)Math.max(0,Math.min(255,u)); yuv[idx+1]=(byte)Math.max(0,Math.min(255,v)); } }
    }
}
