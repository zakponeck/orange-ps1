package com.zakponeck.orangeps1;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    static final int BG=0xFF14101F, PANEL=0xFF211A33, ORANGE=0xFFFF7A00, GOLD=0xFFFFC24D, TXT=0xFFF5F0FF, MUT=0xFFB9AED6;
    static final String[] EXTS={".iso",".bin",".cue",".chd",".pbp",".img",".m3u",".mdf",".toc",".cbn",".exe",".zip"};
    File gamesDir, systemDir, saveDir, statesDir;
    LinearLayout sidebar, content;
    boolean sidebarOpen=false;
    String filter="";
    int tab=0; //0 biblioteca 1 favoritos 2 ajustes 3 creditos
    SharedPreferences prefs;

    protected void onCreate(Bundle b){ super.onCreate(b);
        prefs=getSharedPreferences("orangeps1",MODE_PRIVATE);
        File base=getExternalFilesDir(null); if(base==null) base=getFilesDir();
        gamesDir=new File(base,"games"); systemDir=new File(base,"system");
        saveDir=new File(base,"saves"); statesDir=new File(base,"states");
        for(File f:new File[]{gamesDir,systemDir,saveDir,statesDir}) f.mkdirs();
        build(); checkUpdate(false);
    }
    protected void onResume(){ super.onResume(); if(content!=null) refresh(); }

    GradientDrawable grad(int c1,int c2,int r){ GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{c1,c2}); g.setCornerRadius(r); return g; }
    TextView tv(String s,int size,int color,boolean bold){ TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); if(bold)t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    Button btn(String s,boolean primary){ Button b=new Button(this); b.setText(s); b.setAllCaps(false); b.setTextColor(primary?0xFF1A0E00:TXT);
        b.setBackground(grad(primary?ORANGE:PANEL,primary?GOLD:0xFF2C2244,28)); b.setPadding(24,14,24,14); return b; }

    void build(){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.HORIZONTAL); root.setBackgroundColor(BG);
        sidebar=new LinearLayout(this); sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setBackground(grad(0xFF241536,0xFF171024,0)); sidebar.setPadding(18,28,18,18);
        sidebar.setVisibility(View.GONE);
        TextView logo=tv("🍊 Orange\nPS1",24,ORANGE,true); sidebar.addView(logo);
        sidebar.addView(tv("PCSX ReARMed",12,MUT,false));
        String[] items={"🎮 Biblioteca","⭐ Favoritos","➕ Importar juego","💾 Importar BIOS","⚙️ Ajustes","🔄 Buscar actualización","ℹ️ Créditos"};
        for(int i=0;i<items.length;i++){ final int k=i; Button b=btn(items[i],false);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=14; b.setLayoutParams(lp);
            b.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            b.setOnClickListener(v->{ toggleSidebar(false);
                if(k==0){tab=0;refresh();} else if(k==1){tab=1;refresh();}
                else if(k==2) pickGames(); else if(k==3) pickBios();
                else if(k==4){tab=2;refresh();} else if(k==5) checkUpdate(true);
                else {tab=3;refresh();} });
            sidebar.addView(b); }
        root.addView(sidebar,new LinearLayout.LayoutParams(dp(230),-1));

        LinearLayout main=new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackground(grad(0xFF3A1C00,0xFF1D1430,0)); header.setPadding(16,18,16,18); header.setGravity(Gravity.CENTER_VERTICAL);
        Button menu=btn("☰",true); menu.setOnClickListener(v->toggleSidebar(!sidebarOpen)); header.addView(menu);
        LinearLayout titles=new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL); titles.setPadding(18,0,0,0);
        titles.addView(tv("Orange PS1",26,TXT,true));
        titles.addView(tv(biosStatus(),13,GOLD,false));
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        Button imp=btn("➕ Juego",true); imp.setOnClickListener(v->pickGames()); header.addView(imp);
        main.addView(header);
        ScrollView scroll=new ScrollView(this);
        content=new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(18,18,18,40);
        scroll.addView(content); main.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(main,new LinearLayout.LayoutParams(0,-1,1));
        setContentView(root); refresh();
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    void toggleSidebar(boolean open){ sidebarOpen=open; sidebar.setVisibility(open?View.VISIBLE:View.GONE); }
    String biosStatus(){ File[] f=systemDir.listFiles((d,n)->n.toLowerCase().endsWith(".bin"));
        return (f!=null&&f.length>0)?"BIOS propia lista ✓":"Sin BIOS: importa la tuya (o HLE limitado)"; }

    List<File> games(){ List<File> out=new ArrayList<>();
        File[] fs=gamesDir.listFiles(); if(fs==null) return out;
        for(File f:fs){ String n=f.getName().toLowerCase();
            for(String e:EXTS) if(n.endsWith(e)){ out.add(f); break; } }
        Collections.sort(out,(a,b)->a.getName().compareToIgnoreCase(b.getName())); return out; }
    String pretty(File f){ String n=f.getName(); int i=n.lastIndexOf('.'); if(i>0)n=n.substring(0,i);
        return n.replace('_',' ').replace('-',' ').trim(); }
    String size(File f){ double mb=f.length()/1048576.0; return mb>=1024?String.format(Locale.US,"%.2f GB",mb/1024):String.format(Locale.US,"%.0f MB",mb); }

    void refresh(){ if(content==null)return; content.removeAllViews();
        if(tab==2){ settings(); return; } if(tab==3){ credits(); return; }
        String last=prefs.getString("lastGame","");
        if(tab==0 && !last.isEmpty() && new File(last).exists()){
            Button cont=btn("▶ Continuar: "+pretty(new File(last)),true);
            cont.setOnClickListener(v->play(new File(last)));
            content.addView(cont,new LinearLayout.LayoutParams(-1,dp(58))); spacer(14); }
        EditText search=new EditText(this); search.setHint("Buscar juego…"); search.setText(filter);
        search.setTextColor(TXT); search.setHintTextColor(MUT); search.setBackground(grad(PANEL,0xFF2C2244,24)); search.setPadding(28,18,28,18);
        search.addTextChangedListener(new TextWatcher(){ public void afterTextChanged(Editable e){ filter=e.toString(); refreshListOnly(); }
            public void beforeTextChanged(CharSequence s,int a,int b,int c){} public void onTextChanged(CharSequence s,int a,int b,int c){} });
        content.addView(search); spacer(14);
        listBox=new LinearLayout(this); listBox.setOrientation(LinearLayout.VERTICAL); content.addView(listBox);
        refreshListOnly();
    }
    LinearLayout listBox;
    void spacer(int h){ View v=new View(this); content.addView(v,new LinearLayout.LayoutParams(-1,dp(h))); }
    void refreshListOnly(){ if(listBox==null)return; listBox.removeAllViews();
        List<File> gs=games(); int shown=0;
        Set<String> favs=prefs.getStringSet("favs",new HashSet<>());
        for(File f:gs){ if(tab==1&&!favs.contains(f.getName())) continue;
            if(!filter.isEmpty()&&!pretty(f).toLowerCase().contains(filter.toLowerCase())) continue;
            shown++; listBox.addView(card(f,favs)); View sp=new View(this); listBox.addView(sp,new LinearLayout.LayoutParams(-1,dp(12))); }
        if(shown==0){ TextView t=tv(tab==1?"Sin favoritos todavía. Marca ⭐ en un juego.":
            "Biblioteca vacía.\n\nToca ➕ Juego e importa tus ISO, BIN/CUE, CHD o PBP propios.\nPara multidisco importa el .m3u junto a los discos.\n\nOrange PS1 no incluye juegos ni BIOS.",16,MUT,false);
            t.setPadding(10,30,10,10); listBox.addView(t); }
        else listBox.addView(tv(shown+" juego(s) · "+biosStatus(),13,MUT,false));
    }
    View card(File f,Set<String> favs){
        LinearLayout c=new LinearLayout(this); c.setOrientation(LinearLayout.HORIZONTAL);
        c.setBackground(grad(PANEL,0xFF2A1E47,30)); c.setPadding(16,16,16,16); c.setGravity(Gravity.CENTER_VERTICAL);
        TextView cover=tv("🍊\nPS1",18,0xFFFFFFFF,true); cover.setGravity(Gravity.CENTER);
        cover.setBackground(grad(ORANGE,0xFF8A2BE2,24));
        c.addView(cover,new LinearLayout.LayoutParams(dp(84),dp(84)));
        LinearLayout info=new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(18,0,8,0);
        info.addView(tv(pretty(f),19,TXT,true));
        info.addView(tv(f.getName()+" · "+size(f),12,MUT,false));
        long played=prefs.getLong("play_"+f.getName(),0);
        if(played>0) info.addView(tv("Jugado: "+(played/60000)+" min",12,GOLD,false));
        c.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        Button fav=btn(favs.contains(f.getName())?"⭐":"☆",false);
        fav.setOnClickListener(v->{ Set<String> s=new HashSet<>(prefs.getStringSet("favs",new HashSet<>()));
            if(s.contains(f.getName()))s.remove(f.getName()); else s.add(f.getName());
            prefs.edit().putStringSet("favs",s).apply(); refreshListOnly(); });
        c.addView(fav);
        Button play=btn("▶ Jugar",true); play.setOnClickListener(v->play(f)); c.addView(play);
        c.setOnLongClickListener(v->{ gameMenu(f); return true; });
        return c;
    }
    void gameMenu(File f){ new AlertDialog.Builder(this).setTitle(pretty(f))
        .setItems(new String[]{"▶ Jugar","🗑 Borrar juego (conserva estados)","ℹ️ Ruta"},(d,w)->{
            if(w==0)play(f); else if(w==1) new AlertDialog.Builder(this).setTitle("¿Borrar "+pretty(f)+"?")
                .setMessage("Se borra el archivo importado. Estados y memory card se conservan.")
                .setPositiveButton("Borrar",(a,b)->{ f.delete(); refresh(); }).setNegativeButton("Cancelar",null).show();
            else Toast.makeText(this,f.getAbsolutePath(),Toast.LENGTH_LONG).show(); }).show(); }
    void play(File f){ prefs.edit().putString("lastGame",f.getAbsolutePath()).apply();
        Intent i=new Intent(this,EmulatorActivity.class); i.putExtra("game",f.getAbsolutePath()); startActivity(i); }

    void settings(){ content.addView(tv("⚙️ Ajustes",24,TXT,true)); spacer(10);
        toggle("Mejora de resolución 2x (NEON)", "enhance", false, "Más nítido; si baja FPS, apágalo.");
        toggle("Dithering", "dither", true, "Tramado clásico PS1.");
        toggle("Saltar frames automático", "frameskip", false, "Ayuda en juegos pesados.");
        toggle("Vibración al tocar botones", "vibrate", true, "");
        toggle("Sticks analógicos visibles", "sticks", true, "DualShock completo.");
        toggle("Multitap (hasta 4 jugadores)", "multitap", false, "Para juegos compatibles.");
        choice("Mando", "pad", new String[]{"DualShock","Estándar","Analógico"});
        choice("Región", "region", new String[]{"Automática","NTSC","PAL"});
        choice("Tamaño de controles", "ctrlsize", new String[]{"Normal","Grande","Pequeño"});
        Button bios=btn("💾 Importar BIOS propia",true); bios.setOnClickListener(v->pickBios()); content.addView(bios); spacer(10);
        content.addView(tv(biosStatus()+"\nCarpeta: "+systemDir.getAbsolutePath(),13,MUT,false));
    }
    void toggle(String label,String key,boolean def,String sub){
        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(grad(PANEL,0xFF2C2244,24)); row.setPadding(20,16,20,16);
        LinearLayout info=new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        info.addView(tv(label,17,TXT,true)); if(!sub.isEmpty())info.addView(tv(sub,12,MUT,false));
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=new Switch(this); sw.setChecked(prefs.getBoolean(key,def));
        sw.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(key,on).apply()); row.addView(sw);
        content.addView(row); spacer(10); }
    void choice(String label,String key,String[] opts){
        int cur=prefs.getInt(key,0);
        Button b=btn(label+": "+opts[Math.min(cur,opts.length-1)],false);
        b.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(label).setItems(opts,(d,w)->{
            prefs.edit().putInt(key,w).apply(); refresh(); }).show());
        content.addView(b,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10); }
    void credits(){ content.addView(tv("ℹ️ Créditos",24,TXT,true)); spacer(10);
        content.addView(tv("Orange PS1 v1.0.0\n\nDiseño y app: zakponeck\nvargvikernes05@gmail.com\n\nNúcleo de emulación: PCSX ReARMed (proyecto libretro, GPL-2.0). Licencia completa en los archivos de la app.\n\nSin juegos ni BIOS incluidos: importa tu BIOS (scph1001.bin, scph5501.bin…) y tus juegos propios en ISO, BIN/CUE, CHD, PBP o M3U multidisco.\n\nControles: △ ○ ✕ □, L1/L2/R1/R2, sticks DualShock, Reiniciar visible, 10 estados, memory card y cambio de disco.",16,TXT,false)); }

    void pickGames(){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true); startActivityForResult(i,10); }
    void pickBios(){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); startActivityForResult(i,11); }
    protected void onActivityResult(int req,int res,Intent data){ super.onActivityResult(req,res,data);
        if(res!=RESULT_OK||data==null)return;
        List<Uri> uris=new ArrayList<>();
        if(data.getClipData()!=null) for(int i=0;i<data.getClipData().getItemCount();i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else if(data.getData()!=null) uris.add(data.getData());
        Toast.makeText(this,"Importando "+uris.size()+" archivo(s)…",Toast.LENGTH_SHORT).show();
        new Thread(()->{ int ok=0; for(Uri u:uris){ try{ String name=queryName(u);
                File dst=new File(req==11?systemDir:gamesDir,name);
                try(InputStream in=getContentResolver().openInputStream(u); OutputStream out=new FileOutputStream(dst)){
                    byte[] buf=new byte[1<<16]; int n; while((n=in.read(buf))>0) out.write(buf,0,n); }
                ok++; }catch(Exception e){} }
            final int done=ok; runOnUiThread(()->{ Toast.makeText(this,"Importado(s): "+done,Toast.LENGTH_LONG).show(); build(); }); }).start(); }
    String queryName(Uri u){ String name="juego.iso";
        try(Cursor c=getContentResolver().query(u,null,null,null,null)){
            if(c!=null&&c.moveToFirst()){ int i=c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if(i>=0)name=c.getString(i); } }catch(Exception e){}
        return name.replaceAll("[\\\\/]","_"); }

    void checkUpdate(boolean manual){ new Thread(()->{ try{
        java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(
            "https://api.github.com/repos/zakponeck/orange-ps1/releases/latest").openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(6000); c.setRequestProperty("User-Agent","OrangePS1");
        StringBuilder sb=new StringBuilder(); try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream()))){
            String l; while((l=r.readLine())!=null)sb.append(l); }
        org.json.JSONObject j=new org.json.JSONObject(sb.toString());
        String tag=j.optString("tag_name",""); String url=j.optString("html_url","");
        String cur="v1.0.0";
        runOnUiThread(()->{ if(!tag.isEmpty()&&tag.compareTo(cur)>0)
            new AlertDialog.Builder(this).setTitle("🍊 Actualización encontrada")
                .setMessage("Orange PS1 "+tag+" ya está disponible.")
                .setPositiveButton("Descargar",(d,w)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))))
                .setNegativeButton("Después",null).show();
            else if(manual) Toast.makeText(this,"✓ Ya estás al día (v1.0.0)",Toast.LENGTH_LONG).show(); });
        }catch(Exception e){ if(manual) runOnUiThread(()->Toast.makeText(this,"No se pudo comprobar (sin conexión)",Toast.LENGTH_LONG).show()); } }).start(); }
}
