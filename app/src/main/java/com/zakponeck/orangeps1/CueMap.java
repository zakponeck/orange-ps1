package com.zakponeck.orangeps1;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** CUE "sin copiar": enlaza cada FILE del CUE con su URI SAF para que suenen las pistas CD. */
final class CueMap {
    private CueMap(){}
    private static final Pattern FILE_LINE=Pattern.compile("^\\s*FILE\\s+(?:\"([^\"]*)\"|(\\S+))(.*)$",Pattern.CASE_INSENSITIVE);

    static String baseName(String p){ int i=Math.max(p.lastIndexOf('/'),p.lastIndexOf('\\')); return i>=0?p.substring(i+1):p; }

    /** Nombres (solo archivo) referenciados por las lineas FILE del CUE. */
    static List<String> fileRefs(String cue){ List<String> out=new ArrayList<>();
        for(String line:cue.split("\r?\n")){ Matcher m=FILE_LINE.matcher(line);
            if(m.matches()){ String n=m.group(1)!=null?m.group(1):m.group(2); out.add(baseName(n)); } }
        return out; }

    /** Pistas referenciadas que no estan entre los nombres disponibles (minusculas). */
    static List<String> missing(String cue,Set<String> availableLower){ List<String> out=new ArrayList<>();
        for(String n:fileRefs(cue)) if(!availableLower.contains(n.toLowerCase(Locale.ROOT))) out.add(n);
        return out; }

    /** Reescribe cada FILE con la ruta absoluta dada (nombre en minusculas -> ruta). Devuelve null si falta alguna. */
    static String rewrite(String cue,Map<String,String> paths){ StringBuilder sb=new StringBuilder();
        for(String line:cue.split("\r?\n")){ Matcher m=FILE_LINE.matcher(line);
            if(m.matches()){ String n=baseName(m.group(1)!=null?m.group(1):m.group(2));
                String p=paths.get(n.toLowerCase(Locale.ROOT)); if(p==null)return null;
                sb.append("FILE \"").append(p).append("\"").append(m.group(3)); }
            else sb.append(line);
            sb.append('\n'); }
        return sb.toString(); }

    static File mapFile(Context c,String cueUri){
        File d=new File(c.getFilesDir(),"cuemaps"); d.mkdirs();
        return new File(d,Integer.toHexString(cueUri.hashCode())+"_"+cueUri.length()+".txt"); }

    static void save(Context c,String cueUri,Map<String,String> nameToUri)throws IOException{
        try(Writer w=new OutputStreamWriter(new FileOutputStream(mapFile(c,cueUri)),"UTF-8")){
            for(Map.Entry<String,String> e:nameToUri.entrySet())
                w.write(e.getKey().replace('\t',' ').replace('\n',' ')+"\t"+e.getValue()+"\n"); } }

    static Map<String,String> load(Context c,String cueUri){ Map<String,String> m=new LinkedHashMap<>();
        File f=mapFile(c,cueUri); if(!f.exists())return m;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(f),"UTF-8"))){
            String l; while((l=r.readLine())!=null){ int t=l.indexOf('\t'); if(t>0)m.put(l.substring(0,t),l.substring(t+1)); }
        }catch(IOException e){} return m; }
}
