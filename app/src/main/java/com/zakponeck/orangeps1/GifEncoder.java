package com.zakponeck.orangeps1;
import android.graphics.Bitmap;
import java.io.*;
import java.util.*;
// GIF89a con paleta fija 3-3-2 y LZW, suficiente para clips cortos.
public class GifEncoder {
    public static void write(List<Bitmap> frames,int delayCs,OutputStream out) throws Exception{
        if(frames.isEmpty()) throw new Exception("sin frames");
        int w=frames.get(0).getWidth(), h=frames.get(0).getHeight();
        out.write("GIF89a".getBytes("US-ASCII"));
        writeShort(out,w); writeShort(out,h);
        out.write(0xF7); out.write(0); out.write(0);
        for(int i=0;i<256;i++){ int r=((i>>5)&7)*255/7, g=((i>>2)&7)*255/7, b=(i&3)*255/3;
            out.write(r); out.write(g); out.write(b); }
        // NETSCAPE loop
        out.write(0x21); out.write(0xFF); out.write(11); out.write("NETSCAPE2.0".getBytes("US-ASCII"));
        out.write(3); out.write(1); writeShort(out,0); out.write(0);
        int[] px=new int[w*h];
        for(Bitmap f:frames){
            out.write(0x21); out.write(0xF9); out.write(4); out.write(0);
            writeShort(out,delayCs); out.write(0); out.write(0);
            out.write(0x2C); writeShort(out,0); writeShort(out,0); writeShort(out,w); writeShort(out,h); out.write(0);
            f.getPixels(px,0,w,0,0,w,h);
            byte[] idx=new byte[w*h];
            for(int i=0;i<px.length;i++){ int c=px[i];
                idx[i]=(byte)(((Color_r(c)>>5)<<5)|((Color_g(c)>>5)<<2)|(Color_b(c)>>6)); }
            lzw(out,idx);
        }
        out.write(0x3B); out.flush();
    }
    static int Color_r(int c){return (c>>16)&255;} static int Color_g(int c){return (c>>8)&255;} static int Color_b(int c){return c&255;}
    static void writeShort(OutputStream o,int v)throws Exception{o.write(v&255);o.write((v>>8)&255);}
    static void lzw(OutputStream out,byte[] idx)throws Exception{
        final int minCode=8; out.write(minCode);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        int clear=1<<minCode, eoi=clear+1;
        Map<Integer,Integer> table=new HashMap<>();
        int codeSize=minCode+1, next=eoi+1;
        BitWriter bw=new BitWriter(data);
        bw.write(clear,codeSize);
        int prefix=idx[0]&255;
        for(int i=1;i<idx.length;i++){ int k=idx[i]&255; int key=(prefix<<8)|k;
            Integer code=table.get(key);
            if(code!=null){ prefix=code; }
            else{ bw.write(prefix,codeSize);
                if(next<4096){ table.put(key,next++); if(next>(1<<codeSize)&&codeSize<12)codeSize++; }
                else{ bw.write(clear,codeSize); table.clear(); codeSize=minCode+1; next=eoi+1; }
                prefix=k; } }
        bw.write(prefix,codeSize); bw.write(eoi,codeSize); bw.finish();
        byte[] bytes=data.toByteArray(); int off=0;
        while(off<bytes.length){ int n=Math.min(255,bytes.length-off); out.write(n); out.write(bytes,off,n); off+=n; }
        out.write(0);
    }
    static class BitWriter{ OutputStream o; int buf=0,bits=0; BitWriter(OutputStream o){this.o=o;}
        void write(int code,int size)throws Exception{ buf|=code<<bits; bits+=size;
            while(bits>=8){ o.write(buf&255); buf>>=8; bits-=8; } }
        void finish()throws Exception{ if(bits>0)o.write(buf&255); } }
}
