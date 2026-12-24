package com.zakponeck.orangeps1;
import java.io.*;
import java.util.*;
// Trucos GameShark por juego: archivo cheats/<juego>.txt, líneas nombre|código|1
public class Cheats {
    public static class Cheat{ public String name,code; public boolean on,fav;
        Cheat(String n,String c,boolean o){name=n;code=c;on=o;}
        Cheat(String n,String c,boolean o,boolean f){name=n;code=c;on=o;fav=f;} }
    public static File file(File dir,String game){ return new File(dir,game+".txt"); }
    public static List<Cheat> load(File dir,String game){ List<Cheat> out=new ArrayList<>();
        File f=file(dir,game); if(!f.exists())return out;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(f),"UTF-8"))){
            String l; while((l=r.readLine())!=null){ String[] p=l.split("\\|",4);
                if(p.length>=3) out.add(new Cheat(p[0],p[1],p[2].equals("1"),p.length>3&&p[3].equals("1"))); } }catch(Exception e){}
        return out; }
    public static void save(File dir,String game,List<Cheat> list){ dir.mkdirs();
        try(PrintWriter w=new PrintWriter(new OutputStreamWriter(new FileOutputStream(file(dir,game)),"UTF-8"))){
            for(Cheat c:list) w.println(c.name.replace('|',' ')+"|"+c.code.replace('|',' ')+"|"+(c.on?"1":"0")+"|"+(c.fav?"1":"0"));
        }catch(Exception e){} }
    public static String normalize(String code){
        return code.trim().replaceAll("[\\r\\n]+","+").replaceAll("\\s+"," ").replace(" +","+").replace("+ ","+"); }
    public static int apply(File dir,String game){ Native.resetCheats(); int n=0;
        List<Cheat> list=load(dir,game);
        for(int i=0;i<list.size();i++){ Cheat c=list.get(i);
            if(c.on){ Native.setCheat(i,true,normalize(c.code)); n++; } }
        return n; }
}
