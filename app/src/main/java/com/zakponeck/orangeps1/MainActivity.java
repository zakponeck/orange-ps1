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
    static int BG=0xFF14101F, PANEL=0xFF211A33, ORANGE=0xFFFF7A00, GOLD=0xFFFFC24D;
    static final int TXT=0xFFF5F0FF, MUT=0xFFB9AED6;
    static final int[][] THEMES={{0xFF14101F,0xFF211A33,0xFFFF7A00,0xFFFFC24D},
        {0xFF150F24,0xFF2A1B4A,0xFF9B5CFF,0xFFD6B3FF},{0xFF0B1626,0xFF16283F,0xFF2EA6FF,0xFF8AD8FF},
        {0xFF0E1F16,0xFF18301F,0xFF3ED97E,0xFFB7F0C9},{0xFF24101C,0xFF3A1B2E,0xFFFF5C9E,0xFFFFC2D9},
        {0xFF000000,0xFF101010,0xFFFF7A00,0xFFFFC24D},{0xFF200D0D,0xFF331414,0xFFFF4D4D,0xFFFFB3B3},
        {0xFF06202A,0xFF0C3038,0xFF19D3DA,0xFFA8F0F2}};
    static final String[] THEME_NAMES={"Naranja","Morado","Azul","Verde","Rosa","Negro OLED","Rojo","Cian"};
    static final String[] EXTS={".iso",".bin",".cue",".chd",".pbp",".img",".m3u",".mdf",".toc",".cbn",".exe"};
    static final String[] CTRL_STYLES={"Clasico Orange","Redondos (como NES+SNES)","Original PS1 gris","Neon morado","Azul cristal","Verde retro","Rosa","Cuadrados dorados","Palanca analogica grande"};
    File gamesDir, systemDir, saveDir, statesDir, coversDir, cheatsDir, baseDir;
    File pendingCover;
    LinearLayout sidebar, content; ScrollView sidebarScroll;
    boolean sidebarOpen=false; View sidebarCloseStrip; int sidebarW=0;
    String filter=""; String tagFilter="";
    int tab=0; //0 biblioteca 1 favoritos 2 ajustes 3 creditos 4 stats 5 logros 6 respaldo 7 colecciones
    int awaitingMap=-1; // id PS esperando tecla física del mando
    SharedPreferences prefs;
    long lastActionMs=0;
    boolean gate(){ long now=System.currentTimeMillis(); if(now-lastActionMs<700)return false; lastActionMs=now; return true; }
    // v1.13.3: versión real del paquete (antes créditos/update la traían
    // escrita a mano y quedaba vieja en cada pulido).
    String appVersion(){ try{ String v=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
        return v==null||v.isEmpty()?"1.13.3":v; }catch(Exception e){ return "1.13.3"; } }

    protected void onCreate(Bundle b){ super.onCreate(b);
        prefs=getSharedPreferences("orangeps1",MODE_PRIVATE);
        File base=getExternalFilesDir(null); if(base==null) base=getFilesDir(); baseDir=base;
        int[] th=THEMES[Math.max(0,Math.min(prefs.getInt("theme",0),THEMES.length-1))];
        BG=th[0]; PANEL=th[1]; ORANGE=th[2]; GOLD=th[3];
        gamesDir=new File(base,"games"); systemDir=new File(base,"system");
        saveDir=new File(base,"saves"); statesDir=new File(base,"states");
        coversDir=new File(base,"covers"); cheatsDir=new File(base,"cheats");
        for(File f:new File[]{gamesDir,systemDir,saveDir,statesDir,coversDir,cheatsDir}) f.mkdirs();
        build(); checkUpdate(false); maybeAutoBackup();
    }
    protected void onResume(){ super.onResume(); if(content!=null) refresh(); }

    GradientDrawable grad(int c1,int c2,int r){ GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{c1,c2}); g.setCornerRadius(r); return g; }
    TextView tv(String s,int size,int color,boolean bold){ TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); if(bold)t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    Button btn(String s,boolean primary){ Button b=new Button(this); b.setText(s); b.setAllCaps(false); b.setTextColor(primary?0xFF1A0E00:TXT);
        b.setBackground(grad(primary?ORANGE:PANEL,primary?GOLD:0xFF2C2244,28)); b.setPadding(dp(14),dp(8),dp(14),dp(8)); b.setMinWidth(0); b.setMinimumWidth(0);
        boolean big=prefs!=null&&prefs.getBoolean("big_ui",false);
        b.setMinHeight(dp(big?60:48)); b.setTextSize(big?17:15); b.setContentDescription(s); return b; }

    void build(){
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.HORIZONTAL); root.setBackgroundColor(BG); root.setFitsSystemWindows(true);
        sidebar=new LinearLayout(this); sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setBackground(grad(0xFF241536,0xFF171024,0)); sidebar.setPadding(18,28,18,18);
        TextView logo=tv("🍊 Orange\nPS1",24,ORANGE,true); sidebar.addView(logo);
        sidebar.addView(tv("PCSX ReARMed",12,MUT,false));
        String[] items={"🎮 Biblioteca","⭐ Favoritos","🏷 Colecciones","➕ Importar juego (copia)","📂 Añadir sin copiar","💾 Importar BIOS","📊 Estadísticas","🏆 Logros","🗄 Respaldo y WebDAV","👥 Unirse a sala WiFi","⚙️ Ajustes","🔄 Buscar actualización","ℹ️ Créditos"};
        for(int i=0;i<items.length;i++){ final int k=i; Button b=btn(items[i],false);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=14; b.setLayoutParams(lp);
            b.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            b.setOnClickListener(v->{ toggleSidebar(false);
                if(k==0){tab=0;tagFilter="";refresh();} else if(k==1){tab=1;refresh();}
                else if(k==2){tab=7;refresh();}
                else if(k==3) pickGames(); else if(k==4) addNoCopyDialog(); else if(k==5) pickBios();
                else if(k==6){tab=4;refresh();} else if(k==7){tab=5;refresh();}
                else if(k==8){tab=6;refresh();} else if(k==9) joinRoom();
                else if(k==10){tab=2;refresh();} else if(k==11) checkUpdate(true);
                else {tab=3;refresh();} });
            sidebar.addView(b); }
        ScrollView sideScroll=new ScrollView(this); sideScroll.addView(sidebar);
        sideScroll.setVisibility(View.GONE); sidebarScroll=sideScroll;
        int sw=getResources().getDisplayMetrics().widthPixels; sidebarW=Math.min(dp(272),(int)(sw*0.78f)); root.addView(sideScroll,new LinearLayout.LayoutParams(sidebarW,-1));

        LinearLayout main=new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackground(grad(0xFF3A1C00,0xFF1D1430,0)); header.setPadding(dp(10),dp(10),dp(10),dp(10)); header.setGravity(Gravity.CENTER_VERTICAL);
        Button menu=btn("☰",true); menu.setTextSize(20); menu.setPadding(0,0,0,0); menu.setOnClickListener(v->toggleSidebar(!sidebarOpen)); header.addView(menu,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout titles=new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL); titles.setPadding(dp(10),dp(2),dp(6),dp(2));
        TextView title=tv("Orange PS1",21,TXT,true); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); titles.addView(title);
        TextView sub=tv(biosStatus(),11,GOLD,false); sub.setMaxLines(2); titles.addView(sub);
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        Button imp=btn("➕ Juego",true); imp.setSingleLine(true); imp.setOnClickListener(v->pickGames()); header.addView(imp,new LinearLayout.LayoutParams(-2,dp(52)));
        main.addView(header);
        ScrollView scroll=new ScrollView(this);
        content=new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(18,18,18,40);
        scroll.addView(content); main.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(main,new LinearLayout.LayoutParams(0,-1,1));
        FrameLayout wrap=new FrameLayout(this); wrap.addView(root,new FrameLayout.LayoutParams(-1,-1));
        // Franja borde izquierdo: deslizar -> abre la barra lateral
        View edge=new View(this);
        FrameLayout.LayoutParams edgeLp=new FrameLayout.LayoutParams(dp(18),-1,Gravity.LEFT); edgeLp.topMargin=dp(96); edgeLp.bottomMargin=dp(96); wrap.addView(edge,edgeLp);
        final float[] ex={0}; final boolean[] edrag={false};
        edge.setOnTouchListener((v,e)->{ int act=e.getActionMasked();
            if(sidebarOpen)return false;
            if(act==MotionEvent.ACTION_DOWN){ ex[0]=e.getRawX(); edrag[0]=false; return true; }
            if(act==MotionEvent.ACTION_MOVE){ float dx=e.getRawX()-ex[0];
                if(dx>dp(18)&&!edrag[0]){ edrag[0]=true; sidebarOpen=true;
                    sidebarScroll.setVisibility(View.VISIBLE); sidebarScroll.setTranslationX(-sidebarW); }
                if(edrag[0])sidebarScroll.setTranslationX(Math.min(0,-sidebarW+dx));
                return true; }
            if(act==MotionEvent.ACTION_UP||act==MotionEvent.ACTION_CANCEL){
                if(edrag[0]){ if(sidebarScroll.getTranslationX()>-sidebarW*0.66f)toggleSidebar(true);
                        else toggleSidebar(false); edrag[0]=false; }
                return true; }
            return true; });
        // Zona sobre el contenido con la barra abierta: tocar o deslizar <- cierra
        sidebarCloseStrip=new View(this); sidebarCloseStrip.setVisibility(View.GONE);
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-1); cp.leftMargin=sidebarW;
        wrap.addView(sidebarCloseStrip,cp);
        final float[] cx={0}; final boolean[] cdrag={false};
        sidebarCloseStrip.setOnTouchListener((v,e)->{ int act=e.getActionMasked();
            if(act==MotionEvent.ACTION_DOWN){ cx[0]=e.getRawX(); cdrag[0]=false; return true; }
            if(act==MotionEvent.ACTION_MOVE){ float dx=e.getRawX()-cx[0];
                if(dx<-dp(12))cdrag[0]=true;
                if(cdrag[0])sidebarScroll.setTranslationX(Math.max(-sidebarW,dx));
                return true; }
            if(act==MotionEvent.ACTION_UP||act==MotionEvent.ACTION_CANCEL){
                if(cdrag[0]&&sidebarScroll.getTranslationX()>-sidebarW/3f)toggleSidebar(true);
                else toggleSidebar(false);
                cdrag[0]=false; return true; }
            return true; });
        wrap.setOnApplyWindowInsetsListener((v,in)->{ v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom()); return in; });
        setContentView(wrap); refresh();
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    void toggleSidebar(boolean open){ sidebarOpen=open; if(sidebarScroll==null)return;
        if(sidebarCloseStrip!=null)sidebarCloseStrip.setVisibility(open?View.VISIBLE:View.GONE);
        if(open){ sidebarScroll.setVisibility(View.VISIBLE);
            if(sidebarScroll.getTranslationX()==0)sidebarScroll.setTranslationX(-sidebarW);
            sidebarScroll.animate().translationX(0).setDuration(200).start(); }
        else sidebarScroll.animate().translationX(-sidebarW).setDuration(200)
            .withEndAction(()->{ if(!sidebarOpen){ sidebarScroll.setVisibility(View.GONE);
                sidebarScroll.setTranslationX(0); } }).start(); }
    String biosStatus(){ File[] f=systemDir.listFiles((d,n)->n.toLowerCase().endsWith(".bin"));
        return (f!=null&&f.length>0)?"BIOS propia lista ✓":"Sin BIOS: importa la tuya (o HLE limitado)"; }

    List<File> games(){ List<File> out=new ArrayList<>();
        File[] fs=gamesDir.listFiles(); if(fs==null) return out;
        for(File f:fs){ String n=f.getName().toLowerCase();
            for(String e:EXTS) if(n.endsWith(e)){ out.add(f); break; } }
        Collections.sort(out,(a,b)->a.getName().compareToIgnoreCase(b.getName())); return out; }
    // Juego "sin copiar": solo se guarda el permiso SAF y la ruta; el archivo
    // se queda donde está y se lee en sitio (no ocupa doble espacio).
    static class Entry{ File file; String uri; String name; long size; long mtime;
        Entry(File f){file=f;name=f.getName();size=f.length();mtime=f.lastModified();}
        Entry(String u,String n,long sz){uri=u;name=n;size=sz;}
        boolean external(){return uri!=null;}
        boolean zipRef(){return uri!=null&&uri.contains("|ZIP|");}
        File dummy(){return file!=null?file:new File(name);} }
    static final String[] NOCOPY_EXTS={".iso",".bin",".chd",".pbp",".img",".mdf",".cbn",".exe"};
    static boolean noCopyOk(String n){ String l=n.toLowerCase(Locale.ROOT);
        for(String e:NOCOPY_EXTS) if(l.endsWith(e))return true; return false; }
    List<Entry> entries(){ List<Entry> out=new ArrayList<>();
        for(File f:games()) out.add(new Entry(f));
        for(String rec:prefs.getStringSet("ext_games",new HashSet<>())){
            String[] p=rec.split("\n",3); if(p.length<2)continue;
            long sz=0; try{sz=Long.parseLong(p.length>2?p[2]:"0");}catch(Exception e){}
            out.add(new Entry(p[1],p[0],sz)); }
        Collections.sort(out,(a,b)->a.name.compareToIgnoreCase(b.name)); return out; }
    void saveExternal(String name,String uri,long size){
        Set<String> set=new HashSet<>(prefs.getStringSet("ext_games",new HashSet<>()));
        set.removeIf(r->r.split("\n",3).length>1&&r.split("\n",3)[1].equals(uri));
        set.add(name.replace("\n"," ")+"\n"+uri+"\n"+size);
        prefs.edit().putStringSet("ext_games",set).apply(); }
    void removeExternal(Entry e){ Set<String> set=new HashSet<>(prefs.getStringSet("ext_games",new HashSet<>()));
        set.removeIf(r->r.split("\n",3).length>1&&r.split("\n",3)[1].equals(e.uri));
        prefs.edit().putStringSet("ext_games",set).apply(); }
    void addNoCopyDialog(){ if(!gate())return; new AlertDialog.Builder(this).setTitle("📂 Añadir sin copiar")
        .setMessage("El juego se queda en tu carpeta y Orange lo lee en sitio: no se duplica ni pesa doble. Sirve con ISO, BIN, CHD, PBP, IMG, MDF, CBN, EXE y ZIP. ZIP sin duplicar: la biblioteca guarda solo una referencia a tu ZIP original; al jugar se descomprime unicamente ese juego a la cache temporal y se borra al salir (como My Boy/DraStic). Ya no se guarda descomprimido en datos. CUE multitrack: elige la carpeta descomprimida (CUE + Track BIN) o selecciona CUE y todos sus BIN a la vez; un CUE solo no abre. M3U suelto necesita sus hermanos.")
        .setItems(new String[]{"📄 Elegir archivo(s) sin copiar","🗂 Elegir carpeta sin copiar"},(d,w)->{
            if(w==0){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i,41); }
            else { Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i,40); } }).show(); }
    String pretty(File f){ String n=f.getName(); int i=n.lastIndexOf('.'); if(i>0)n=n.substring(0,i);
        return n.replace('_',' ').replace('-',' ').trim(); }
    String sizeOf(long len){ double mb=len/1048576.0; return mb>=1024?String.format(Locale.US,"%.2f GB",mb/1024):String.format(Locale.US,"%.0f MB",mb); }
    String size(File f){ double mb=f.length()/1048576.0; return mb>=1024?String.format(Locale.US,"%.2f GB",mb/1024):String.format(Locale.US,"%.0f MB",mb); }

    void refresh(){ if(content==null)return; content.removeAllViews();
        if(tab==2){ settings(); return; } if(tab==3){ credits(); return; }
        if(tab==4){ stats(); return; } if(tab==5){ achievements(); return; } if(tab==6){ backup(); return; }
        if(tab==7){ collections(); return; }
        String last=prefs.getString("lastGame","");
        Entry lastEntry=null;
        if(last.startsWith("ext:")){ String[] p=last.substring(4).split("\n",2);
            if(p.length==2) lastEntry=new Entry(p[0],p[1],0); }
        else if(!last.isEmpty()&&new File(last).exists()) lastEntry=new Entry(new File(last));
        if(tab==0 && lastEntry!=null){
            final Entry le=lastEntry;
            Button cont=btn("▶ Continuar: "+pretty(le.dummy()),true);
            cont.setOnClickListener(v->play(le));
            content.addView(cont,new LinearLayout.LayoutParams(-1,dp(58))); spacer(14); }
        if(tab==0){ Button nc=btn("📂 Añadir sin copiar (archivo o carpeta, sin duplicar)",true);
            nc.setOnClickListener(v->addNoCopyDialog());
            content.addView(nc,new LinearLayout.LayoutParams(-1,dp(54))); spacer(12); }
        if(!tagFilter.isEmpty()){ Button tf=btn("🏷 Colección: "+tagFilter+"  ✕ quitar filtro",true);
            tf.setOnClickListener(v->{tagFilter="";refresh();});
            content.addView(tf,new LinearLayout.LayoutParams(-1,dp(52))); spacer(12); }
        String[] sorts={"Nombre","Más jugado","Reciente","Tamaño"};
        LinearLayout rowBtns=new LinearLayout(this); rowBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button sortB=btn("⇅ "+sorts[Math.max(0,Math.min(prefs.getInt("sort",0),3))],false);
        sortB.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Ordenar biblioteca")
            .setItems(sorts,(d,w)->{prefs.edit().putInt("sort",w).apply();refresh();}).show());
        rowBtns.addView(sortB,new LinearLayout.LayoutParams(0,dp(52),1));
        Button lote=btn("🖼 Portadas en lote",false); lote.setOnClickListener(v->batchCovers());
        LinearLayout.LayoutParams llp=new LinearLayout.LayoutParams(0,dp(52),1); llp.leftMargin=dp(10);
        rowBtns.addView(lote,llp); content.addView(rowBtns); spacer(12);
        EditText search=new EditText(this); search.setHint("Buscar juego, archivo o etiqueta…"); search.setText(filter);
        search.setContentDescription("Buscar juego");
        search.setTextColor(TXT); search.setHintTextColor(MUT); search.setBackground(grad(PANEL,0xFF2C2244,24)); search.setPadding(28,18,28,18);
        search.addTextChangedListener(new TextWatcher(){ public void afterTextChanged(Editable e){ filter=e.toString(); refreshListOnly(); }
            public void beforeTextChanged(CharSequence s,int a,int b,int c){} public void onTextChanged(CharSequence s,int a,int b,int c){} });
        content.addView(search); spacer(14);
        listBox=new LinearLayout(this); listBox.setOrientation(LinearLayout.VERTICAL); content.addView(listBox);
        refreshListOnly();
    }
    LinearLayout listBox;
    final java.util.HashMap<String,Bitmap> coverCache=new java.util.HashMap<>();
    Bitmap coverBitmap(File f){ String k=f.getAbsolutePath()+"@"+f.lastModified();
        Bitmap b=coverCache.get(k); if(b!=null)return b;
        BitmapFactory.Options o=new BitmapFactory.Options(); o.inSampleSize=2; b=BitmapFactory.decodeFile(f.getAbsolutePath(),o);
        if(b!=null){ if(coverCache.size()>60)coverCache.clear(); coverCache.put(k,b); }
        return b; }
    void spacer(int h){ View v=new View(this); content.addView(v,new LinearLayout.LayoutParams(-1,dp(h))); }
    List<String> tagsOf(File f){ String s=prefs.getString("tags_"+f.getName(),"");
        List<String> out=new ArrayList<>(); for(String t:s.split(",")){ t=t.trim(); if(!t.isEmpty())out.add(t); } return out; }
    void refreshListOnly(){ if(listBox==null)return; listBox.removeAllViews();
        List<Entry> gs=entries(); int shown=0;
        int sort=prefs.getInt("sort",0);
        if(sort==1)Collections.sort(gs,(a,b)->Long.compare(prefs.getLong("play_"+b.name,0),prefs.getLong("play_"+a.name,0)));
        else if(sort==2)Collections.sort(gs,(a,b)->Long.compare(b.mtime,a.mtime));
        else if(sort==3)Collections.sort(gs,(a,b)->Long.compare(b.size,a.size));
        Set<String> favs=prefs.getStringSet("favs",new HashSet<>());
        for(Entry e:gs){ File f=e.dummy(); if(tab==1&&!favs.contains(f.getName())) continue;
            if(!tagFilter.isEmpty()&&!tagsOf(f).contains(tagFilter)) continue;
            if(!filter.isEmpty()){ String q=filter.toLowerCase();
                String hay=(pretty(f)+" "+f.getName()+" "+String.join(" ",tagsOf(f))).toLowerCase();
                if(!hay.contains(q)) continue; }
            shown++; listBox.addView(card(e,favs)); View sp=new View(this); listBox.addView(sp,new LinearLayout.LayoutParams(-1,dp(12))); }
        if(shown==0){ TextView t=tv(tab==1?"Sin favoritos todavía. Marca ⭐ en un juego.":
            "Biblioteca vacía.\n\n📂 Añadir sin copiar: elige tu ISO/CHD/PBP o tu carpeta y se lee en sitio, sin duplicar.\n➕ Juego importa copiando (BIN/CUE o M3U suelto). Un ZIP ya NO se descomprime en datos: queda como referencia y solo se abre temporal en cache al jugar.\n\nOrange PS1 no incluye juegos ni BIOS.",16,MUT,false);
            t.setPadding(10,30,10,10); listBox.addView(t); }
        else listBox.addView(tv(shown+" juego(s) · "+biosStatus(),13,MUT,false));
    }
    View card(Entry e,Set<String> favs){ File f=e.dummy();
        LinearLayout c=new LinearLayout(this); c.setOrientation(LinearLayout.HORIZONTAL);
        c.setBackground(grad(PANEL,0xFF2A1E47,30)); c.setPadding(16,16,16,16); c.setGravity(Gravity.CENTER_VERTICAL);
        File coverFile=new File(coversDir,f.getName()+".png");
        if(coverFile.exists()){ ImageView iv=new ImageView(this);
            iv.setImageBitmap(coverBitmap(coverFile));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            c.addView(iv,new LinearLayout.LayoutParams(dp(84),dp(84))); }
        else{ TextView cover=tv("🍊\nPS1",18,0xFFFFFFFF,true); cover.setGravity(Gravity.CENTER);
            cover.setBackground(grad(ORANGE,0xFF8A2BE2,24));
            c.addView(cover,new LinearLayout.LayoutParams(dp(84),dp(84))); }
        LinearLayout info=new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(18,0,8,0);
        TextView tt=tv(pretty(f),19,TXT,true); tt.setSingleLine(true);
        tt.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(tt);
        TextView st=tv(f.getName()+" · "+sizeOf(e.size)+(e.zipRef()?" · 📦 ZIP sin duplicar":e.external()?" · 📂 sin copiar":""),12,MUT,false); st.setSingleLine(true);
        st.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(st);
        long played=prefs.getLong("play_"+f.getName(),0);
        if(played>0) info.addView(tv("Jugado: "+(played/60000)+" min",12,GOLD,false));
        List<String> tg=tagsOf(f); if(!tg.isEmpty()) info.addView(tv("🏷 "+String.join(" · ",tg),12,GOLD,false));
        c.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        Button fav=btn(favs.contains(f.getName())?"⭐":"☆",false);
        fav.setOnClickListener(v->{ Set<String> s=new HashSet<>(prefs.getStringSet("favs",new HashSet<>()));
            if(s.contains(f.getName()))s.remove(f.getName()); else s.add(f.getName());
            prefs.edit().putStringSet("favs",s).apply(); refreshListOnly(); });
        c.addView(fav);
        Button play=btn("▶ Jugar",true); play.setOnClickListener(v->play(e)); c.addView(play);
        c.setOnLongClickListener(v->{ gameMenu(e); return true; });
        return c;
    }
    void gameMenu(Entry e){ File f=e.dummy(); new AlertDialog.Builder(this).setTitle(pretty(f))
        .setItems(new String[]{"▶ Jugar","🏷 Etiquetas / colección","🖼 Portada online (a pedido)","🖼 Portada desde archivo","🎩 Trucos GameShark","🎛 Ajustes y perfil C75 de este juego",e.external()?"🗑 Quitar de biblioteca (no borra tu archivo)":"🗑 Borrar juego (conserva estados)","ℹ️ Ruta"},(d,w)->{
            if(w==0)play(e);
            else if(w==1)tagsMenu(f);
            else if(w==2)onlineCover(f);
            else if(w==3){ pendingCover=f; Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("image/*"); startActivityForResult(i,12); }
            else if(w==4)cheatsMenu(f);
            else if(w==5)perGameMenu(f);
            else if(w==6) new AlertDialog.Builder(this)
                .setTitle(e.external()?"¿Quitar "+pretty(f)+" de la biblioteca?":"¿Borrar "+pretty(f)+"?")
                .setMessage(e.external()?"Solo se quita la referencia: tu archivo original NO se borra. Estados y memory card se conservan."
                    :"Se borra el archivo importado. Estados y memory card se conservan.")
                .setPositiveButton(e.external()?"Quitar":"Borrar",(a,b)->{
                    if(e.external())removeExternal(e); else f.delete(); refresh(); })
                .setNegativeButton("Cancelar",null).show();
            else Toast.makeText(this,e.external()?"Sin copiar · "+e.uri:f.getAbsolutePath(),Toast.LENGTH_LONG).show(); }).show(); }
    List<String> missingLocalCueRefs(File cue){
        try{ String txt=new String(java.nio.file.Files.readAllBytes(cue.toPath()),"UTF-8");
            Set<String> have=new HashSet<>(); File[] fs=gamesDir.listFiles();
            if(fs!=null)for(File f:fs)have.add(f.getName().toLowerCase(Locale.ROOT));
            return CueMap.missing(txt,have); }catch(Exception ex){ return new ArrayList<>(); } }
    void pickFolderNoCopy(){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i,40); }
    void play(Entry e){ if(!gate())return;
        // CUE importado solo (sin sus Track BIN): el nucleo lo rechaza.
        // Reparacion guiada en vez de error generico: elegir la carpeta
        // descomprimida sin copiar enlaza CUE + todas las pistas CD.
        if(!e.external()&&e.file!=null&&e.name.toLowerCase(Locale.ROOT).endsWith(".cue")){
            List<String> miss=missingLocalCueRefs(e.file);
            if(!miss.isEmpty()){ new AlertDialog.Builder(this)
                .setTitle("🎵 Faltan las pistas de este CUE")
                .setMessage(e.name+" referencia "+miss.size()+" archivo(s) BIN que no estan junto a el (ej. "+miss.get(0)+"). Un CUE solo no trae el juego ni la musica: necesita su Track 01 y las pistas de audio hermanas.\n\nRecomendado sin duplicar: descomprime el 7z/ZIP en una carpeta y elige esa carpeta; Orange enlaza el CUE con todas sus pistas y suena menu/historia. O importa copiando el CUE junto con TODOS sus BIN a la vez.")
                .setPositiveButton("🗂 Elegir carpeta sin copiar",(d,w)->pickFolderNoCopy())
                .setNeutralButton("➕ Importar CUE + BIN copiando",(d,w)->pickGames())
                .setNegativeButton("Cancelar",null).show(); return; } }
        Intent i=new Intent(this,EmulatorActivity.class);
        if(e.external()){ prefs.edit().putString("lastGame","ext:"+e.uri+"\n"+e.name).apply();
            i.putExtra("game",e.name); i.putExtra("gameUri",e.uri); }
        else { prefs.edit().putString("lastGame",e.file.getAbsolutePath()).apply();
            i.putExtra("game",e.file.getAbsolutePath()); }
        startActivity(i); }

    void settings(){ content.addView(tv("⚙️ Ajustes",24,TXT,true)); spacer(10);
        profileChoice();
        content.addView(tv("Perfiles: 256 MB ultra ligero (1x, buffers chicos, rebobinado espaciado), Ligero ePSXe, Equilibrado C75, Calidad 2x+CRT, 720p suave y 1080p suave buscando 60 FPS. Honesto: PCSX ReARMed renderiza máximo 2x NEON; 720/1080 es presentación suave bilineal (menos pixelado), no render nativo 1080p tipo DuckStation. El perfil por juego manda sobre el global.",13,MUT,false)); spacer(10);
        toggle("Mejora de resolución 2x (NEON)", "enhance", false, "Solo manda en Equilibrado; Calidad/720p/1080p ya la activan y Ligero/256 MB la apagan.");
        toggle("Dithering", "dither", true, "Tramado clásico PS1.");
        toggle("Saltar frames automático", "frameskip", false, "Ayuda en juegos pesados.");
        toggle("Vibración al tocar botones", "vibrate", true, "");
        toggle("Sticks analógicos visibles", "sticks", true, "DualShock completo.");
        toggle("Multitap (hasta 4 jugadores)", "multitap", false, "Para juegos compatibles.");
        choice("Mando", "pad", new String[]{"DualShock","Estándar","Analógico"});
        choice("Región", "region", new String[]{"Automática","NTSC","PAL"});
        choice("Tamaño de controles", "ctrlsize", new String[]{"Normal","Grande","Pequeño"});
        choice("🎮 Estilo de controles", "ctrlstyle", CTRL_STYLES);
        content.addView(tv("✏️ Ocultar/mostrar botón por botón: en partida, ☰ → Editar controles. Se guarda por juego y al mostrar vuelve a su sitio y tamaño exactos; el botón ☰ nunca se oculta.",13,MUT,false)); spacer(10);
        Button liberar=btn("🧹 Liberar espacio · ZIP sin duplicar",false);
        liberar.setOnClickListener(v->liberarEspacio());
        content.addView(liberar,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10);
        content.addView(tv("ZIP sin duplicar: tu ZIP original no se copia ni se descomprime en datos; al jugar solo ese juego va a cache temporal y se borra al salir. Borrar cache en Android si lo libera. Los juegos importados copiando de antes siguen en datos hasta que los borres de la biblioteca.",13,MUT,false)); spacer(10);
        choice("Filtro de pantalla", "filter", new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"});
        choice("Aspecto de pantalla", "aspect", new String[]{"Original (4:3 aprox.)","Pantalla completa","Centrado sin estirar"});
        content.addView(tv("Gráficos honestos: PCSX ReARMed no ofrece PGXP, Vulkan ni render nativo 1080p tipo DuckStation; Orange ofrece mejora interna 2x NEON, presentación suave 720p/1080p, filtros CRT/scanlines y aspecto. No se finge lo que el núcleo no hace.",13,MUT,false)); spacer(10);
        toggle("Rebobinar (guardar puntos cada 3 s)", "rewind", true, "En el menú de partida: ⏪ Rebobinar.");
        content.addView(tv("♿ Accesibilidad y mando",18,TXT,true)); spacer(8);
        toggle("Botones grandes en biblioteca", "big_ui", false, "Texto y botones más grandes. Reabre Ajustes para verlo en todo.");
        toggle("Controles de partida más opacos", "ctrl_opaque", false, "Botones táctiles casi sólidos, se ven mejor sobre el juego.");
        Button mapB=btn("🎮 Mapeo de mando físico",false); mapB.setOnClickListener(v->gamepadMap());
        content.addView(mapB,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10);
        Button theme=btn("🎨 Tema: "+THEME_NAMES[Math.max(0,Math.min(prefs.getInt("theme",0),THEME_NAMES.length-1))],false);
        theme.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Tema").setItems(THEME_NAMES,(d,w)->{
            prefs.edit().putInt("theme",w).apply(); recreate(); }).show());
        content.addView(theme,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10);
        Button ra=btn("🏅 RetroAchievements: perfil y puntos",false); ra.setOnClickListener(v->raConfig());
        content.addView(ra,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10);
        Button bios=btn("💾 Importar BIOS propia",true); bios.setOnClickListener(v->pickBios()); content.addView(bios); spacer(10);
        content.addView(tv(biosStatus()+"\nCarpeta: "+systemDir.getAbsolutePath(),13,MUT,false));
    }
    static final String[] PROFILE_NAMES={"","Equilibrado C75","Ligero tipo ePSXe","Calidad (2x + CRT)","Ultra ligero 256 MB","720p suave · meta 60 FPS","1080p suave · meta 60 FPS"};
    int globalProfile(){ int p=prefs.getInt("perf_profile",-1); if(p>=1)return Math.min(p,6);
        return prefs.getBoolean("perf_epsxe",true)?2:1; }
    void profileChoice(){ Button b=btn("⚡ Perfil de rendimiento: "+PROFILE_NAMES[globalProfile()],true);
        b.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("⚡ Perfil de rendimiento (global)")
            .setItems(new String[]{"Equilibrado C75: 1x/2x a tu ajuste, sin saltar frames",
                "Ligero tipo ePSXe: 1x, frameskip auto, audio ligero, sin filtros",
                "Calidad: 2x NEON + CRT suave (puede bajar FPS)",
                "Ultra ligero 256 MB: 1x, buffers chicos, rebobinado cada 30 s, meta 60 FPS",
                "720p suave: 2x NEON + presentación 720p bilineal + CRT suave, meta 60 FPS",
                "1080p suave: 2x NEON + presentación 1080p bilineal + CRT suave, meta 60 FPS"},
                (d,w)->{ int p=w+1; prefs.edit().putInt("perf_profile",p)
                    .putBoolean("perf_epsxe",p==2||p==4).apply(); refresh(); }).show());
        content.addView(b,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10); }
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
        int cur=Math.max(0,Math.min(prefs.getInt(key,0),opts.length-1));
        Button b=btn(label+": "+opts[Math.min(cur,opts.length-1)],false);
        b.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(label).setItems(opts,(d,w)->{
            prefs.edit().putInt(key,w).apply(); refresh(); }).show());
        content.addView(b,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10); }
    void credits(){ content.addView(tv("ℹ️ Créditos",24,TXT,true)); spacer(10);
        content.addView(tv("Orange PS1 v"+appVersion()+"\n\nDiseño y app: zakponeck\nvargvikernes05@gmail.com\n\nNúcleo de emulación: PCSX ReARMed (proyecto libretro, GPL-2.0). Licencia completa en los archivos de la app.\n\nSin juegos ni BIOS incluidos: importa tu BIOS (scph1001.bin, scph5501.bin…) y tus juegos propios en ISO, BIN/CUE, CHD, PBP o M3U multidisco.\n\nControles: △ ○ ✕ □, L1/L2/R1/R2, sticks DualShock, Reiniciar visible, 10 estados, memory card y cambio de disco.\n\n📂 Sin copiar: ISO/BIN/CHD/PBP se leen en sitio sin duplicar. ZIP sin duplicar: referencia a tu ZIP original, solo ese juego se descomprime a cache temporal al jugar y se borra al salir. CUE/M3U sueltos se importan con sus hermanos o dentro de un ZIP.\n\n✨ Novedades v1.13.3 (pulido honesto): la versión de esta pantalla y del buscador de actualización ahora sale del paquete real (ya no queda vieja), y aquí quedan qué probar y los límites. Núcleo, perfiles, controles, memory cards y estados no cambian; misma firma, instala encima.\n🧪 Qué probar en tu realme C75: Pac-Man BIN+CUE multitrack sin copiar (música de menú/historia), ☰ → Reiniciar juego, perfil Equilibrado vs 720p suave mirando FPS/únicos del HUD, y Liberar espacio.\n⚠️ Límites honestos: PCSX ReARMed renderiza máximo 2x NEON; 720p/1080p suave es presentación bilineal, no render nativo ni PGXP/Vulkan tipo DuckStation, y 60 FPS no se promete en todos los juegos. Un BIN/IMG suelto sin su hoja de pistas puede perder la música CD, y el .ccd no se enlaza como un CUE: para música completa usa BIN+CUE juntos o CHD. Sin juegos ni BIOS incluidos.",16,TXT,false)); }

    void pickGames(){ if(!gate())return; Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true); startActivityForResult(i,10); }
    void pickBios(){ if(!gate())return; Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); startActivityForResult(i,11); }
    protected void onActivityResult(int req,int res,Intent data){ super.onActivityResult(req,res,data);
        if(res!=RESULT_OK||data==null)return;
        if(req==12&&pendingCover!=null&&data.getData()!=null){ final File game=pendingCover; final Uri u=data.getData();
            new Thread(()->{ try(InputStream in=getContentResolver().openInputStream(u)){
                Bitmap bmp=BitmapFactory.decodeStream(in); saveCover(game,bmp);
                runOnUiThread(()->{ Toast.makeText(this,"Portada guardada",Toast.LENGTH_SHORT).show(); refresh(); });
            }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"No se pudo guardar portada",Toast.LENGTH_LONG).show()); } }).start(); return; }
        if(req==30&&data.getData()!=null){ exportZipTo(data.getData()); return; }
        if(req==31&&data.getData()!=null){ importZipFrom(data.getData()); return; }
        if(req==32&&data.getData()!=null){ exportMemcardsTo(data.getData()); return; }
        if(req==33&&data.getData()!=null){ importMemcardFrom(data.getData()); return; }
        if(req==41){ List<Uri> us=new ArrayList<>();
            if(data.getClipData()!=null) for(int i=0;i<data.getClipData().getItemCount();i++) us.add(data.getClipData().getItemAt(i).getUri());
            else if(data.getData()!=null) us.add(data.getData());
            int ok=0,skip=0; Map<String,Uri> sibs=new HashMap<>(); Set<String> usedU=new HashSet<>();
            for(Uri u:us) sibs.put(queryName(u).toLowerCase(Locale.ROOT),u);
            for(Uri u:us){ String name=queryName(u);
                if(name.toLowerCase(Locale.ROOT).endsWith(".cue")){
                    try{ getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                    for(Uri t:sibs.values()) try{ getContentResolver().takePersistableUriPermission(t,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                    if(registerCueNoCopy(name,u,sibs,usedU)>0)ok++; else skip++; continue; }
                if(name.toLowerCase(Locale.ROOT).endsWith(".zip")){
                    try{ getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                    final Uri zu=u; new Thread(()->{ int n=0; try{n=registerZip(zu);}catch(Exception e){}
                        final int nn=n; runOnUiThread(()->{ Toast.makeText(this,nn+" juego(s) del ZIP, sin duplicar",Toast.LENGTH_LONG).show(); refresh(); }); }).start();
                    continue; }
                if(!noCopyOk(name)){ skip++; continue; }
                if(usedU.contains(u.toString()))continue;
                try{ getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                saveExternal(name,u.toString(),querySize(u)); ok++; }
            Toast.makeText(this,ok+" añadido(s) sin copiar"+(skip>0?" · "+skip+" no sirve sin copiar (CUE sin todas sus pistas BIN elegidas a la vez, o M3U suelto)":""),Toast.LENGTH_LONG).show();
            refresh(); return; }
        if(req==40&&data.getData()!=null){ final Uri tree=data.getData();
            try{ getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
            Toast.makeText(this,"Escaneando carpeta sin copiar…",Toast.LENGTH_SHORT).show();
            new Thread(()->{ int[] r={0,0};
                scanTreeNoCopy(tree,android.provider.DocumentsContract.getTreeDocumentId(tree),0,r);
                // Si la carpeta registro el CUE completo, quitar el CUE
                // huerfano local del mismo nombre (sin pistas) para que no
                // quede una entrada rota duplicada en la biblioteca.
                Set<String> extNames=new HashSet<>();
                for(String rec:prefs.getStringSet("ext_games",new HashSet<>())) extNames.add(rec.split("\n",3)[0].toLowerCase(Locale.ROOT));
                File[] lf=gamesDir.listFiles();
                if(lf!=null)for(File f:lf) if(f.getName().toLowerCase(Locale.ROOT).endsWith(".cue")
                    &&extNames.contains(f.getName().toLowerCase(Locale.ROOT))
                    &&!missingLocalCueRefs(f).isEmpty()) f.delete();
                runOnUiThread(()->{ Toast.makeText(this,r[0]+" juego(s) de la carpeta, sin copiar"
                    +(r[1]>0?" · "+r[1]+" CUE incompleto/M3U sin copiar":""),Toast.LENGTH_LONG).show(); refresh(); }); }).start();
            return; }
        List<Uri> uris=new ArrayList<>();
        if(data.getClipData()!=null) for(int i=0;i<data.getClipData().getItemCount();i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else if(data.getData()!=null) uris.add(data.getData());
        Toast.makeText(this,"Importando "+uris.size()+" archivo(s)…",Toast.LENGTH_SHORT).show();
        new Thread(()->{ int ok=0,incompleteCue=0;
            Set<String> selected=new HashSet<>();
            for(Uri u:uris) selected.add(queryName(u).toLowerCase(Locale.ROOT));
            File[] existing=gamesDir.listFiles();
            if(existing!=null)for(File f:existing)selected.add(f.getName().toLowerCase(Locale.ROOT));
            for(Uri u:uris){ try{ String name=queryName(u);
                if(req!=11&&name.toLowerCase(Locale.ROOT).endsWith(".cue")){
                    String txt=readTextUri(u);
                    if(txt==null||!CueMap.missing(txt,selected).isEmpty()){ incompleteCue++; continue; } }
                if(req!=11&&name.toLowerCase(Locale.ROOT).endsWith(".zip")){
                    try{ getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                    ok+=registerZip(u); continue; }
                File dir=req==11?systemDir:gamesDir; File dst=new File(dir,name);
                // Nombre exacto siempre: renombrar a " (2)" rompe las
                // referencias FILE del CUE multitrack. Reimportar reemplaza.
                File tmp=new File(dir,dst.getName()+".part");
                try(InputStream in=getContentResolver().openInputStream(u); OutputStream out=new FileOutputStream(tmp)){
                    if(in==null)throw new Exception("sin flujo");
                    byte[] buf=new byte[1<<16]; int n; long total=0;
                    while((n=in.read(buf))>0){ total+=n; if(total>2L*1024*1024*1024)throw new Exception("demasiado grande"); out.write(buf,0,n); }
                    if(total<=0)throw new Exception("vacio"); }
                if(dst.exists())dst.delete();
                if(!tmp.renameTo(dst)){ tmp.delete(); throw new Exception("rename"); }
                ok++; }catch(Exception e){ try{ File dir2=req==11?systemDir:gamesDir; new File(dir2,queryName(u)+".part").delete(); }catch(Exception ignored){} } }
            final int done=ok,inc=incompleteCue; runOnUiThread(()->{
                if(inc>0) new AlertDialog.Builder(this).setTitle("🎵 CUE sin sus pistas")
                    .setMessage("No importe el CUE solo: faltan sus archivos BIN (Track 01 + pistas de audio) y asi no abre ni suena la musica. Descomprime el 7z/ZIP en una carpeta y elige esa carpeta sin copiar, o selecciona el CUE junto con TODOS sus BIN a la vez.")
                    .setPositiveButton("🗂 Elegir carpeta sin copiar",(d,w)->pickFolderNoCopy())
                    .setNegativeButton("Entendido",null).show();
                else Toast.makeText(this,"Importado(s): "+done,Toast.LENGTH_LONG).show();
                build(); }); }).start(); }
    long querySize(Uri u){ try(Cursor c=getContentResolver().query(u,null,null,null,null)){
            if(c!=null&&c.moveToFirst()){ int i=c.getColumnIndex(OpenableColumns.SIZE);
                if(i>=0&&!c.isNull(i))return c.getLong(i); } }catch(Exception e){} return 0; }
    String readTextUri(Uri u){ try(InputStream in=getContentResolver().openInputStream(u);
            java.io.ByteArrayOutputStream bo=new java.io.ByteArrayOutputStream()){
            byte[] b=new byte[8192]; int n,t=0; while(in!=null&&(n=in.read(b))>0){ t+=n; if(t>262144)return null; bo.write(b,0,n); }
            return bo.toString("UTF-8"); }catch(Exception e){ return null; } }
    void removeExternalUri(String uri){ Set<String> set=new HashSet<>(prefs.getStringSet("ext_games",new HashSet<>()));
        set.removeIf(r->r.split("\n",3).length>1&&r.split("\n",3)[1].equals(uri));
        prefs.edit().putStringSet("ext_games",set).apply(); }
    /** Registra un CUE sin copiar enlazando sus pistas (nombre->uri). Devuelve cuántos FILE enlazó, o -1 si faltan. */
    int registerCueNoCopy(String cueName,Uri cueUri,Map<String,Uri> siblings,Set<String> used){
        String txt=readTextUri(cueUri); if(txt==null)return -1;
        List<String> refs=CueMap.fileRefs(txt); if(refs.isEmpty())return -1;
        Map<String,String> map=new LinkedHashMap<>();
        for(String n:refs){ Uri t=siblings.get(n.toLowerCase(Locale.ROOT)); if(t==null)return -1; map.put(n.toLowerCase(Locale.ROOT),t.toString()); }
        try{ CueMap.save(this,cueUri.toString(),map); }catch(Exception e){ return -1; }
        long total=0; for(String u:map.values()) total+=querySize(Uri.parse(u));
        for(String u:map.values()){ used.add(u); removeExternalUri(u); }
        saveExternal(cueName,cueUri.toString(),total); return refs.size(); }
    void scanTreeNoCopy(Uri tree,String docId,int depth,int[] r){
        if(depth>4||r[0]+r[1]>1000)return;
        Uri children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree,docId);
        List<String[]> ents=new ArrayList<>();
        try(Cursor c=getContentResolver().query(children,new String[]{
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                android.provider.DocumentsContract.Document.COLUMN_SIZE},null,null,null)){
            if(c==null)return;
            while(c.moveToNext()) ents.add(new String[]{c.getString(0),c.getString(1),c.getString(2),c.isNull(3)?"0":String.valueOf(c.getLong(3))});
        }catch(Exception e){ return; }
        // 1) CUE de esta carpeta: enlaza sus pistas para que suene la musica CD
        Map<String,Uri> sib=new HashMap<>(); Set<String> used=new HashSet<>();
        for(String[] e:ents) if(e[1]!=null&&!android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(e[2]))
            sib.put(e[1].toLowerCase(Locale.ROOT),android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,e[0]));
        for(String[] e:ents){ if(e[1]==null||!e[1].toLowerCase(Locale.ROOT).endsWith(".cue"))continue;
            Uri doc=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,e[0]);
            if(registerCueNoCopy(e[1],doc,sib,used)>0)r[0]++; else r[1]++; }
        // 2) resto de archivos
        for(String[] e:ents){ String id=e[0],name=e[1],mime=e[2];
            if(android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){ scanTreeNoCopy(tree,id,depth+1,r); continue; }
            if(name==null)continue; String l=name.toLowerCase(Locale.ROOT);
            Uri doc=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,id);
            if(used.contains(doc.toString()))continue;
            if(noCopyOk(name)){ saveExternal(name,doc.toString(),Long.parseLong(e[3])); r[0]++; }
            else if(l.endsWith(".zip")){ try{ r[0]+=registerZip(doc); }catch(Exception ex){} }
            else if(l.endsWith(".m3u")||l.endsWith(".toc")) r[1]++; } }
    // ZIP sin duplicar (como My Boy/DraStic): se indexan las entradas sin
    // descomprimir nada a datos; referencias ligeras uri|ZIP|entrada. Al
    // jugar, EmulatorActivity descomprime solo ese juego a cache temporal.
    int registerZip(Uri u)throws Exception{
        List<String[]> found=new ArrayList<>();
        try(InputStream in=getContentResolver().openInputStream(u);
            java.util.zip.ZipInputStream z=new java.util.zip.ZipInputStream(in)){
            java.util.zip.ZipEntry e;
            while((e=z.getNextEntry())!=null){ if(e.isDirectory())continue;
                String base=new File(e.getName()).getName();
                String l=base.toLowerCase(Locale.ROOT); boolean good=false;
                for(String x:EXTS) if(l.endsWith(x)){good=true;break;}
                if(good) found.add(new String[]{e.getName(),base,String.valueOf(Math.max(0,e.getSize()))});
                z.closeEntry(); } }
        if(found.isEmpty())return 0;
        boolean prio=false;
        for(String[] f:found){ String l=f[1].toLowerCase(Locale.ROOT);
            if(l.endsWith(".cue")||l.endsWith(".m3u")||l.endsWith(".chd")||l.endsWith(".pbp")||l.endsWith(".iso"))prio=true; }
        int ok=0;
        for(String[] f:found){ String l=f[1].toLowerCase(Locale.ROOT);
            if(prio&&!(l.endsWith(".cue")||l.endsWith(".m3u")||l.endsWith(".chd")||l.endsWith(".pbp")||l.endsWith(".iso")))continue;
            long sz=0; try{sz=Long.parseLong(f[2]);}catch(Exception ex){}
            saveExternal(f[1],u.toString()+"|ZIP|"+f[0],sz); ok++; }
        return ok; }
    long dirSize(File f){ if(f==null||!f.exists())return 0; if(f.isFile())return f.length();
        long t=0; File[] fs=f.listFiles(); if(fs!=null)for(File c:fs)t+=dirSize(c); return t; }
    void deleteTree(File f){ if(f==null||!f.exists())return;
        if(f.isDirectory()){ File[] fs=f.listFiles(); if(fs!=null)for(File c:fs)deleteTree(c); }
        f.delete(); }
    void liberarEspacio(){ new Thread(()->{
        long antes=0;
        for(String d:new String[]{"zipgame","cuegame","media"}){
            File cd=new File(getCacheDir(),d); antes+=dirSize(cd); deleteTree(cd); }
        for(String z:new String[]{"respaldo.zip","memorycards.zip"}){
            File zf=new File(getCacheDir(),z); if(zf.exists()){ antes+=zf.length(); zf.delete(); } }
        int parts=0; File[] fs=gamesDir.listFiles();
        if(fs!=null)for(File f:fs)if(f.getName().endsWith(".part")){ antes+=f.length(); if(f.delete())parts++; }
        long interno=dirSize(gamesDir); long cache=dirSize(getCacheDir());
        final long freed=antes; final int pp=parts;
        runOnUiThread(()->new AlertDialog.Builder(this).setTitle("🧹 Liberar espacio")
            .setMessage("Temporal ZIP/CUE/media en cache borrado: "+sizeOf(freed)+(pp>0?" (incluye "+pp+" incompleto(s) .part)":"")
                +" | Juegos importados copiando (datos): "+sizeOf(interno)
                +" | Cache total ahora: "+sizeOf(cache)
                +" | Los ZIP nuevos ya no se descomprimen en datos: referencia a tu original y cache temporal al jugar. Si un juego viejo importado copiando pesa mucho, borralo de la biblioteca y vuelve a anadir su ZIP sin copiar; estados y memory card se conservan.")
            .setPositiveButton("Entendido",null).show()); }).start(); }
    String queryName(Uri u){ String name="juego.iso";
        try(Cursor c=getContentResolver().query(u,null,null,null,null)){
            if(c!=null&&c.moveToFirst()){ int i=c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if(i>=0)name=c.getString(i); } }catch(Exception e){}
        if(name==null||name.trim().isEmpty())name="juego.iso";
        return name.replaceAll("[\\\\/]","_"); }


    boolean newer(String a,String b){ try{
        String[] x=a.replace("v","").split("\\."), y=b.replace("v","").split("\\.");
        for(int i=0;i<3;i++){ int xi=i<x.length?Integer.parseInt(x[i]):0, yi=i<y.length?Integer.parseInt(y[i]):0;
            if(xi!=yi)return xi>yi; } }catch(Exception e){} return false; }
    void saveCover(File game,Bitmap bmp)throws Exception{ if(bmp==null)throw new Exception("imagen");
        int w=240,h=Math.max(1,Math.min(512,bmp.getHeight()*240/Math.max(1,bmp.getWidth())));
        Bitmap scaled=Bitmap.createScaledBitmap(bmp,w,h,true);
        try(FileOutputStream o=new FileOutputStream(new File(coversDir,game.getName()+".png"))){
            scaled.compress(Bitmap.CompressFormat.PNG,100,o); } }
    boolean fetchCover(File f){ String[] names={pretty(f),f.getName().replaceAll("\\.[^.]+$","")};
        for(String name:names){ try{
            String enc=java.net.URLEncoder.encode(name,"UTF-8").replace("+","%20");
            java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(
                "https://thumbnails.libretro.com/Sony%20-%20PlayStation/Named_Boxarts/"+enc+".png").openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setRequestProperty("User-Agent","OrangePS1");
            if(c.getResponseCode()==200&&c.getContentLengthLong()<=8L*1024*1024){
                byte[] data; try(InputStream in=c.getInputStream()){ java.io.ByteArrayOutputStream bos=new java.io.ByteArrayOutputStream();
                    byte[] buf=new byte[32768]; int n; while((n=in.read(buf))>0){ if(bos.size()+n>8*1024*1024)throw new Exception("portada grande"); bos.write(buf,0,n); } data=bos.toByteArray(); }
                Bitmap bmp=BitmapFactory.decodeByteArray(data,0,data.length);
                if(bmp!=null){ saveCover(f,bmp); return true; } }
        }catch(Exception e){} } return false; }
    void onlineCover(File f){ Toast.makeText(this,"Buscando portada online…",Toast.LENGTH_SHORT).show();
        new Thread(()->{ boolean ok=fetchCover(f);
            runOnUiThread(()->{ Toast.makeText(this,ok?"Portada encontrada ✓":
                "Sin portada online para ese nombre. Usa portada desde archivo.",Toast.LENGTH_LONG).show(); if(ok)refresh(); });
        }).start(); }
    void batchCovers(){ List<File> missing=new ArrayList<>();
        for(Entry e:entries()){ File f=e.dummy(); if(!new File(coversDir,f.getName()+".png").exists()) missing.add(f); }
        if(missing.isEmpty()){ Toast.makeText(this,"Todos tus juegos ya tienen portada ✓",Toast.LENGTH_LONG).show(); return; }
        new AlertDialog.Builder(this).setTitle("🖼 Portadas en lote")
            .setMessage("Buscar online solo las "+missing.size()+" portada(s) que faltan, una por una. Puede tardar según tu conexión.")
            .setPositiveButton("Buscar",(d,w)->{ Toast.makeText(this,"Buscando "+missing.size()+" portada(s)…",Toast.LENGTH_LONG).show();
                new Thread(()->{ int ok=0; for(File f:missing) if(fetchCover(f))ok++;
                    final int done=ok; runOnUiThread(()->{ Toast.makeText(this,
                        "Portadas: "+done+" encontrada(s), "+(missing.size()-done)+" sin resultado",Toast.LENGTH_LONG).show(); refresh(); }); }).start(); })
            .setNegativeButton("Cancelar",null).show(); }
    void tagsMenu(File f){ EditText e=new EditText(this);
        e.setHint("Ej. RPG, carreras, favoritos de infancia");
        e.setText(String.join(", ",tagsOf(f)));
        new AlertDialog.Builder(this).setTitle("🏷 Etiquetas · "+pretty(f)).setView(e)
            .setMessage("Separadas por comas. Cada etiqueta es una colección en ☰ → Colecciones y se puede buscar.")
            .setPositiveButton("Guardar",(d,w)->{ List<String> out=new ArrayList<>();
                for(String t:e.getText().toString().split(",")){ t=t.trim(); if(!t.isEmpty()&&!out.contains(t))out.add(t); }
                prefs.edit().putString("tags_"+f.getName(),String.join(",",out)).apply(); refresh(); })
            .setNegativeButton("Cancelar",null).show(); }
    void collections(){ content.addView(tv("🏷 Colecciones",24,TXT,true)); spacer(8);
        content.addView(tv("Salen de las etiquetas de cada juego (mantén presionado un juego → Etiquetas). Toca una para ver solo esos juegos.",14,MUT,false)); spacer(12);
        TreeMap<String,Integer> counts=new TreeMap<>();
        for(Entry e:entries()) for(String t:tagsOf(e.dummy())) counts.put(t,counts.getOrDefault(t,0)+1);
        if(counts.isEmpty()){ content.addView(tv("Sin colecciones todavía. Ponle etiquetas a un juego y aparecerán aquí.",16,MUT,false)); return; }
        for(Map.Entry<String,Integer> e:counts.entrySet()){ final String tag=e.getKey();
            Button b=btn("🏷 "+tag+"  ·  "+e.getValue()+" juego(s)",false);
            b.setOnClickListener(v->{ tagFilter=tag; tab=0; refresh(); });
            content.addView(b,new LinearLayout.LayoutParams(-1,dp(56))); spacer(10); } }
    void cheatsMenu(File f){ cheatsMenu(f,"",false); }
    void cheatsMenu(File f,String query,boolean onlyFav){ List<Cheats.Cheat> all=Cheats.load(cheatsDir,f.getName());
        List<Cheats.Cheat> list=new ArrayList<>();
        for(Cheats.Cheat c:all){ if(onlyFav&&!c.fav)continue;
            if(!query.isEmpty()&&!(c.name+" "+c.code).toLowerCase().contains(query.toLowerCase()))continue; list.add(c); }
        String[] items=new String[list.size()+3];
        for(int i=0;i<list.size();i++) items[i]=(list.get(i).on?"✅ ":"⬜ ")+(list.get(i).fav?"⭐ ":"")+list.get(i).name;
        items[list.size()]="🔎 Buscar truco"+(query.isEmpty()?"":" (filtro: "+query+")");
        items[list.size()+1]=onlyFav?"⭐ Viendo solo favoritos (toca para ver todos)":"⭐ Ver solo favoritos";
        items[list.size()+2]="➕ Agregar truco GameShark";
        new AlertDialog.Builder(this).setTitle("🎩 Trucos · "+pretty(f)).setItems(items,(d,w)->{
            if(w==list.size()){ EditText e=new EditText(this); e.setHint("Nombre o código"); e.setText(query);
                new AlertDialog.Builder(this).setTitle("🔎 Buscar truco").setView(e)
                    .setPositiveButton("Buscar",(a,b)->cheatsMenu(f,e.getText().toString().trim(),onlyFav))
                    .setNeutralButton("Quitar filtro",(a,b)->cheatsMenu(f,"",onlyFav))
                    .setNegativeButton("Cancelar",(a,b)->cheatsMenu(f,query,onlyFav)).show(); }
            else if(w==list.size()+1) cheatsMenu(f,query,!onlyFav);
            else if(w==list.size()+2) addCheat(f);
            else { Cheats.Cheat c=list.get(w);
                new AlertDialog.Builder(this).setTitle((c.fav?"⭐ ":"")+c.name)
                .setMessage(c.code)
                .setPositiveButton(c.on?"Desactivar":"Activar",(a,b)->{
                    c.on=!c.on; Cheats.save(cheatsDir,f.getName(),all); cheatsMenu(f,query,onlyFav); })
                .setNegativeButton("Borrar",(a,b)->{ all.remove(c); Cheats.save(cheatsDir,f.getName(),all); cheatsMenu(f,query,onlyFav); })
                .setNeutralButton(c.fav?"Quitar ⭐":"Marcar ⭐",(a,b)->{
                    c.fav=!c.fav; Cheats.save(cheatsDir,f.getName(),all); cheatsMenu(f,query,onlyFav); }).show(); }
        }).show(); }
    void addCheat(File f){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(40,20,40,0);
        EditText name=new EditText(this); name.setHint("Nombre, ej. Vida infinita"); box.addView(name);
        EditText code=new EditText(this); code.setHint("Código GameShark, ej. 80012345 00FF"); box.addView(code);
        new AlertDialog.Builder(this).setTitle("➕ Truco GameShark").setView(box)
            .setPositiveButton("Guardar",(d,w)->{ String n=name.getText().toString().trim(), c=code.getText().toString().trim();
                if(n.isEmpty()||c.isEmpty()){ Toast.makeText(this,"Falta nombre o código",Toast.LENGTH_LONG).show(); return; }
                List<Cheats.Cheat> list=Cheats.load(cheatsDir,f.getName());
                list.add(new Cheats.Cheat(n,c,true)); Cheats.save(cheatsDir,f.getName(),list);
                Toast.makeText(this,"Truco guardado y activado",Toast.LENGTH_SHORT).show(); cheatsMenu(f); })
            .setNegativeButton("Cancelar",null).show(); }
    void applyProfile(File f,int profile){ String g=f.getName();
        SharedPreferences.Editor e=prefs.edit(); e.putInt("profile_"+g,profile);
        if(profile==0){ e.putInt("pg_enhance_"+g,-1).putInt("pg_frameskip_"+g,-1).putInt("pg_filter_"+g,-1); }
        else if(profile==1){ e.putInt("pg_enhance_"+g,0).putInt("pg_frameskip_"+g,0).putInt("pg_filter_"+g,0); }
        else if(profile==2||profile==4){ e.putInt("pg_enhance_"+g,0).putInt("pg_frameskip_"+g,1).putInt("pg_filter_"+g,0); }
        else if(profile>=5){ e.putInt("pg_enhance_"+g,1).putInt("pg_frameskip_"+g,1).putInt("pg_filter_"+g,1); }
        else { e.putInt("pg_enhance_"+g,1).putInt("pg_frameskip_"+g,0).putInt("pg_filter_"+g,1); }
        e.apply(); }
    void perGameMenu(File f){ String g=f.getName();
        String[] labels={"Mejora 2x","Saltar frames","Sticks visibles","Tamaño controles","Mando","Filtro pantalla"};
        String[] keys={"enhance","frameskip","sticks","ctrlsize","pad","filter"};
        String[] profiles={"Global (sin perfil)","Equilibrado C75","Ligero tipo ePSXe","Calidad (2x + CRT)","Ultra ligero 256 MB","720p suave 60","1080p suave 60"};
        String[] items=new String[labels.length+1];
        items[0]="⚡ Perfil: "+profiles[Math.max(0,Math.min(prefs.getInt("profile_"+g,0),6))];
        for(int i=0;i<labels.length;i++){ int v=prefs.getInt("pg_"+keys[i]+"_"+g,-1);
            String[] ctrl={"Normal","Grande","Pequeño"}, pad={"DualShock","Estándar","Analógico"},
                     filt={"Ninguno","CRT suave","CRT fuerte","Scanlines"};
            items[i+1]=labels[i]+": "+(v<0?"Global":(i<3?(v==1?"Sí":"No"):(i==3?ctrl[Math.max(0,Math.min(v,2))]:(i==4?pad[Math.max(0,Math.min(v,2))]:filt[Math.max(0,Math.min(v,3))])))); }
        new AlertDialog.Builder(this).setTitle("🎛 Ajustes · "+pretty(f)).setItems(items,(d,w)->{
            if(w==0){ new AlertDialog.Builder(this).setTitle("⚡ Perfil para este juego")
                .setItems(new String[]{"Global (sin perfil)","Equilibrado C75: sin 2x, sin saltar frames",
                    "Ligero tipo ePSXe: 1x, frameskip auto, audio ligero, sin filtros","Calidad: 2x + CRT suave (puede bajar FPS)",
                    "Ultra ligero 256 MB: 1x, buffers chicos, meta 60 FPS",
                    "720p suave: 2x + presentación 720p, meta 60 FPS",
                    "1080p suave: 2x + presentación 1080p, meta 60 FPS"},
                    (a,b)->{ applyProfile(f,b); perGameMenu(f); }).show(); return; }
            int k=w-1; int v=prefs.getInt("pg_"+keys[k]+"_"+g,-1); int max=k<3?1:(k==5?3:2);
            v++; if(v>max)v=-1; prefs.edit().putInt("pg_"+keys[k]+"_"+g,v).apply(); perGameMenu(f); })
            .setPositiveButton("Listo",null).show(); }
    long totalPlayed(){ long t=0; for(Entry e:entries()) t+=prefs.getLong("play_"+e.name,0); return t; }
    void stats(){ content.addView(tv("📊 Estadísticas",24,TXT,true)); spacer(10);
        List<Entry> gs=entries(); File best=null; long bestMs=0;
        for(Entry e:gs){ long ms=prefs.getLong("play_"+e.name,0); if(ms>bestMs){bestMs=ms;best=e.dummy();} }
        int states=0; File[] sf=statesDir.listFiles(); if(sf!=null)for(File x:sf)if(!x.getName().endsWith(".part"))states++;
        int covers=0; File[] cf=coversDir.listFiles(); if(cf!=null)covers=cf.length;
        int cheats=0; for(Entry e:gs) cheats+=Cheats.load(cheatsDir,e.name).size();
        String s="Juegos en biblioteca: "+gs.size()
            +"\nFavoritos: "+prefs.getStringSet("favs",new HashSet<>()).size()
            +"\nTiempo jugado total: "+(totalPlayed()/60000)+" min"
            +"\nMás jugado: "+(best==null?"—":pretty(best)+" ("+(bestMs/60000)+" min)")
            +"\nEstados guardados: "+states+"\nPortadas: "+covers+"\nTrucos GameShark: "+cheats
            +"\nCapturas/GIF/MP4: "+prefs.getInt("captures",0)
            +"\nColecciones: "+collectionCount()
            +"\nRespaldo automático: "+(prefs.getBoolean("auto_backup",false)?"activado":"apagado")
            +"\n"+biosStatus();
        content.addView(tv(s,17,TXT,false)); }
    void achievements(){ content.addView(tv("🏆 Logros locales",24,TXT,true)); spacer(10);
        long mins=totalPlayed()/60000; int gs=entries().size();
        int states=0; File[] sf=statesDir.listFiles(); if(sf!=null)states=sf.length;
        Object[][] list={
            {"🍊 Primer juego importado",gs>=1},{"🎮 Biblioteca de 5 juegos",gs>=5},
            {"🕹 Biblioteca de 20 juegos",gs>=20},{"⏱ 30 minutos jugados",mins>=30},
            {"🔥 5 horas jugadas",mins>=300},{"👑 20 horas jugadas",mins>=1200},
            {"💾 Primer estado guardado",states>=1},{"💾 10 estados guardados",states>=10},
            {"📸 Primera captura",prefs.getInt("captures",0)>=1},
            {"🎩 Primer truco GameShark",hasCheat()},{"⭐ Primer favorito",!prefs.getStringSet("favs",new HashSet<>()).isEmpty()},
            {"🖼 Primera portada",coversDir.listFiles()!=null&&coversDir.listFiles().length>0}};
        for(Object[] a:list){ boolean ok=(Boolean)a[1];
            content.addView(tv((ok?"🏆 ":"🔒 ")+a[0],17,ok?GOLD:MUT,ok)); spacer(8); }
        content.addView(tv("Logros de arriba: solo locales, sin cuentas ni servidor.",13,MUT,false)); spacer(14);
        content.addView(tv("🏅 RetroAchievements",20,TXT,true)); spacer(8);
        String raUser=prefs.getString("ra_user",""), raSum=prefs.getString("ra_summary","");
        content.addView(tv(raUser.isEmpty()?"Sin cuenta vinculada todavía.":("Cuenta: "+raUser+(raSum.isEmpty()?"":"\n"+raSum)),15,TXT,false)); spacer(8);
        content.addView(tv("Consulta tu perfil y puntos con tu usuario y tu API key (se guarda solo en tu teléfono, nunca se pide tu contraseña). Honesto: sin rcheevos integrado en PCSX ReARMed no hay desbloqueo oficial dentro del juego; esto es consulta de perfil, no logros en partida.",13,MUT,false)); spacer(10);
        Button raB=btn(raUser.isEmpty()?"🏅 Vincular RetroAchievements":"🏅 Consultar perfil RetroAchievements",true);
        raB.setOnClickListener(v->raConfig()); content.addView(raB,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10);
        Button raWeb=btn("🌐 Abrir retroachievements.org",false);
        raWeb.setOnClickListener(v->{ try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://retroachievements.org/")));}catch(Exception e){Toast.makeText(this,"Sin navegador disponible",Toast.LENGTH_LONG).show();} });
        content.addView(raWeb,new LinearLayout.LayoutParams(-1,dp(54))); }
    void raConfig(){
        LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(20),dp(8),dp(20),dp(4));
        EditText user=new EditText(this); user.setHint("Usuario RetroAchievements"); user.setText(prefs.getString("ra_user",""));
        user.setTextColor(TXT); user.setHintTextColor(MUT); user.setSingleLine(true); user.setMinHeight(dp(52)); col.addView(user);
        EditText key=new EditText(this); key.setHint("API key (solo en tu teléfono; déjala vacía para conservar la guardada)");
        key.setTextColor(TXT); key.setHintTextColor(MUT); key.setSingleLine(true); key.setMinHeight(dp(52));
        key.setInputType(129); col.addView(key);
        new AlertDialog.Builder(this).setTitle("🏅 RetroAchievements (perfil)").setView(col)
            .setMessage("Consulta puntos hardcore/softcore. No pide tu contraseña. El desbloqueo dentro del juego no está en PCSX ReARMed (sin rcheevos).")
            .setPositiveButton("Consultar",(d,w)->{
                String u=user.getText().toString().trim(); if(u.isEmpty())u=prefs.getString("ra_user","");
                String k=key.getText().toString().trim(); if(k.isEmpty())k=prefs.getString("ra_key","");
                final String fu=u, fk=k;
                if(fu.isEmpty()||fk.isEmpty()){ Toast.makeText(this,"Falta usuario o API key de RetroAchievements",Toast.LENGTH_LONG).show(); return; }
                prefs.edit().putString("ra_user",fu).putString("ra_key",fk).apply();
                Toast.makeText(this,"Consultando RetroAchievements…",Toast.LENGTH_SHORT).show();
                new Thread(()->{ try{
                    String url="https://retroachievements.org/API/API_GetUserSummary.php?z="+java.net.URLEncoder.encode(fu,"UTF-8")
                        +"&y="+java.net.URLEncoder.encode(fk,"UTF-8")+"&u="+java.net.URLEncoder.encode(fu,"UTF-8")+"&g=5&a=5";
                    java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
                    c.setConnectTimeout(10000); c.setReadTimeout(10000);
                    if(c.getResponseCode()!=200) throw new IOException("servidor respondió "+c.getResponseCode());
                    ByteArrayOutputStream bos=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
                    try(InputStream in=c.getInputStream()){ while((n=in.read(buf))>0)bos.write(buf,0,n); }
                    String body=bos.toString("UTF-8");
                    String pts=raField(body,"TotalPoints"), soft=raField(body,"TotalSoftcorePoints");
                    if(pts.equals("?")||soft.equals("?")) throw new IOException("usuario o API key no válidos");
                    String sum=pts+" puntos hardcore · "+soft+" softcore";
                    prefs.edit().putString("ra_summary",sum).apply();
                    runOnUiThread(()->{ Toast.makeText(this,fu+": "+sum,Toast.LENGTH_LONG).show(); if(tab==5)refresh(); });
                }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"RetroAchievements falló: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start();
            }).setNegativeButton("Cancelar",null).show(); }
    static String raField(String json,String name){
        int i=json.indexOf("\""+name+"\""); if(i<0)return "?";
        int c=json.indexOf(':',i); if(c<0)return "?";
        int j=c+1; while(j<json.length()&&" \t\n".indexOf(json.charAt(j))>=0)j++;
        int k=j; while(k<json.length()&&Character.isDigit(json.charAt(k)))k++;
        return k>j?json.substring(j,k):"?"; }
    int collectionCount(){ Set<String> s=new HashSet<>();
        for(Entry e:entries()) s.addAll(tagsOf(e.dummy())); return s.size(); }
    boolean hasCheat(){ for(Entry e:entries()) if(!Cheats.load(cheatsDir,e.name).isEmpty())return true; return false; }
    void backup(){ content.addView(tv("🗄 Respaldo y WebDAV",24,TXT,true)); spacer(10);
        content.addView(tv("Respaldo ZIP: estados, memory cards, portadas y trucos. No incluye juegos ni BIOS.",14,MUT,false)); spacer(10);
        addBtn("⬆ Exportar respaldo ZIP",()->{ Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE,"orange-ps1-respaldo.zip"); startActivityForResult(i,30); });
        addBtn("⬇ Importar respaldo ZIP",()->pick(31));
        addBtn("💾 Exportar memory cards (ZIP)",()->{ Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE,"orange-ps1-memorycards.zip"); startActivityForResult(i,32); });
        addBtn("💾 Importar memory card / ZIP",()->pick(33));
        spacer(6); content.addView(tv("WebDAV (tu servidor, ej. Nextcloud):",16,TXT,true)); spacer(8);
        addBtn("⚙️ Configurar WebDAV",this::webdavConfig);
        addBtn("☁ Subir respaldo a WebDAV",()->webdav(true));
        addBtn("☁ Bajar respaldo de WebDAV",()->webdav(false));
        addBtn("☁ Subir solo memory cards a WebDAV",()->webdavMemcards(true));
        addBtn("☁ Bajar solo memory cards de WebDAV",()->webdavMemcards(false));
        spacer(6); content.addView(tv("🕒 Respaldo automático local",16,TXT,true)); spacer(6);
        content.addView(tv("Se guarda en la carpeta backups de la app al abrirla si ya venció el plazo (Android no lo corre con la app cerrada). Conserva los últimos 3. Sin juegos ni BIOS.",13,MUT,false)); spacer(8);
        toggle("Respaldo automático", "auto_backup", false, "");
        choice("Cada cuánto", "auto_backup_days", new String[]{"Diario","Cada 3 días","Semanal"});
        long ab=prefs.getLong("auto_backup_last",0);
        content.addView(tv(ab==0?"Último automático: nunca":"Último automático: "+
            new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm").format(new Date(ab)),13,MUT,false)); spacer(8);
        addBtn("🕒 Hacer respaldo local ahora",()->runAutoBackup(true));
        String url=prefs.getString("dav_url","");
        content.addView(tv(url.isEmpty()?"WebDAV sin configurar.":"WebDAV: "+url,13,MUT,false)); }
    void addBtn(String s,Runnable r){ Button b=btn(s,false); b.setOnClickListener(v->r.run());
        content.addView(b,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10); }
    void pick(int req){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); startActivityForResult(i,req); }
    File makeBackupZip()throws Exception{ File zip=new File(getCacheDir(),"respaldo.zip");
        try(java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(new FileOutputStream(zip))){
            for(String dir:new String[]{"saves","states","covers","cheats"}){
                File d=new File(baseDir,dir); File[] fs=d.listFiles(); if(fs==null)continue;
                for(File f:fs) if(f.isFile()){ z.putNextEntry(new java.util.zip.ZipEntry(dir+"/"+f.getName()));
                    try(FileInputStream in=new FileInputStream(f)){ byte[] buf=new byte[8192]; int n;
                        while((n=in.read(buf))>0)z.write(buf,0,n); } z.closeEntry(); } } }
        return zip; }
    void restoreZip(InputStream in)throws Exception{ int n=0;
        try(java.util.zip.ZipInputStream z=new java.util.zip.ZipInputStream(in)){
            java.util.zip.ZipEntry e; byte[] buf=new byte[8192];
            while((e=z.getNextEntry())!=null){ String name=e.getName();
                if(e.isDirectory())continue;
                if(!(name.startsWith("saves/")||name.startsWith("states/")||name.startsWith("covers/")||name.startsWith("cheats/")))continue;
                if(name.contains("..")||name.startsWith("/")||name.endsWith(".part"))continue;
                File dst=new File(baseDir,name);
                String canon=dst.getCanonicalPath();
                if(!canon.startsWith(baseDir.getCanonicalPath()))continue;
                dst.getParentFile().mkdirs();
                if(++n>500)throw new Exception("demasiados archivos");
                File part=new File(dst.getParentFile(),dst.getName()+".part");
                long total=0;
                try{ try(FileOutputStream o=new FileOutputStream(part)){ int r; while((r=z.read(buf))>0){ total+=r;
                    if(total>64L*1024*1024)throw new Exception("archivo demasiado grande"); o.write(buf,0,r); } }
                    if(!part.renameTo(dst))throw new Exception("rename");
                }catch(Exception ex){ part.delete(); throw ex; } } }
        if(n==0)throw new Exception("zip vacío"); }
    void exportZipTo(Uri u){ new Thread(()->{ try{ File zip=makeBackupZip();
            try(OutputStream o=getContentResolver().openOutputStream(u); FileInputStream in=new FileInputStream(zip)){
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
            runOnUiThread(()->Toast.makeText(this,"Respaldo exportado ✓",Toast.LENGTH_LONG).show());
        }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"Error al exportar: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    void importZipFrom(Uri u){ new Thread(()->{ try(InputStream in=getContentResolver().openInputStream(u)){
            restoreZip(in); runOnUiThread(()->{ Toast.makeText(this,"Respaldo importado ✓",Toast.LENGTH_LONG).show(); refresh(); });
        }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"Error al importar: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    void exportMemcardsTo(Uri u){ new Thread(()->{ try{
            try(java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(getContentResolver().openOutputStream(u))){
                File[] fs=saveDir.listFiles(); if(fs!=null) for(File f:fs) if(f.isFile()){
                    z.putNextEntry(new java.util.zip.ZipEntry("saves/"+f.getName()));
                    try(FileInputStream in=new FileInputStream(f)){ byte[] buf=new byte[8192]; int n;
                        while((n=in.read(buf))>0)z.write(buf,0,n); } z.closeEntry(); } }
            runOnUiThread(()->Toast.makeText(this,"Memory cards exportadas ✓",Toast.LENGTH_LONG).show());
        }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"Error: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    void importMemcardFrom(Uri u){ new Thread(()->{ try{
            String name=queryName(u);
            if(name.toLowerCase().endsWith(".zip")){ try(InputStream in=getContentResolver().openInputStream(u)){ restoreZip(in); } }
            else { File dst=new File(saveDir,name); File part=new File(saveDir,name+".part");
                try{ long total=0;
                    try(InputStream in=getContentResolver().openInputStream(u);
                        OutputStream o=new FileOutputStream(part)){
                        byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0){ total+=n;
                            if(total>16L*1024*1024)throw new Exception("memory card demasiado grande");
                            o.write(buf,0,n); } }
                    if(total==0||!part.renameTo(dst))throw new Exception("memory card vacía o inválida");
                }catch(Exception ex){ part.delete(); throw ex; } }
            runOnUiThread(()->Toast.makeText(this,"Memory card importada ✓",Toast.LENGTH_LONG).show());
        }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"Error: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    void maybeAutoBackup(){ if(!prefs.getBoolean("auto_backup",false))return;
        long[] days={1,3,7}; long gap=days[Math.max(0,Math.min(prefs.getInt("auto_backup_days",0),2))]*24L*3600*1000;
        if(System.currentTimeMillis()-prefs.getLong("auto_backup_last",0)>=gap) runAutoBackup(false); }
    void runAutoBackup(boolean manual){ new Thread(()->{ try{ File zip=makeBackupZip();
            File dir=new File(baseDir,"backups"); dir.mkdirs();
            String name="orange-ps1-auto-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmm").format(new Date())+".zip";
            File dst=new File(dir,name);
            try(FileInputStream in=new FileInputStream(zip); FileOutputStream o=new FileOutputStream(dst)){
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
            File[] all=dir.listFiles((d,n)->n.startsWith("orange-ps1-auto-"));
            if(all!=null){ Arrays.sort(all,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
                for(int i=3;i<all.length;i++) all[i].delete(); }
            prefs.edit().putLong("auto_backup_last",System.currentTimeMillis()).apply();
            runOnUiThread(()->{ Toast.makeText(this,"Respaldo local guardado ✓ "+name,Toast.LENGTH_LONG).show(); if(manual&&tab==6)refresh(); });
        }catch(Exception e){ if(manual)runOnUiThread(()->Toast.makeText(this,"Respaldo local error: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    File makeMemcardZip()throws Exception{ File zip=new File(getCacheDir(),"memorycards.zip");
        try(java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(new FileOutputStream(zip))){
            File[] fs=saveDir.listFiles(); int n=0; if(fs!=null) for(File f:fs) if(f.isFile()){
                z.putNextEntry(new java.util.zip.ZipEntry("saves/"+f.getName())); n++;
                try(FileInputStream in=new FileInputStream(f)){ byte[] buf=new byte[8192]; int r;
                    while((r=in.read(buf))>0)z.write(buf,0,r); } z.closeEntry(); }
            if(n==0)throw new Exception("sin memory cards todavía"); }
        return zip; }
    void webdavMemcards(boolean upload){ String base=prefs.getString("dav_url","");
        if(base.isEmpty()){ Toast.makeText(this,"Configura WebDAV primero",Toast.LENGTH_LONG).show(); return; }
        new AlertDialog.Builder(this).setTitle(upload?"☁ Subir memory cards":"☁ Bajar memory cards")
            .setMessage(upload?"Sube solo tus memory cards a tu WebDAV (archivo orange-ps1-memorycards.zip), sin estados ni portadas."
                :"Baja solo las memory cards de tu WebDAV y reemplaza las locales con ese archivo. Haz respaldo antes si dudas.")
            .setPositiveButton(upload?"Subir":"Bajar",(d,w)->{ Toast.makeText(this,upload?"Subiendo memory cards…":"Bajando memory cards…",Toast.LENGTH_SHORT).show();
                new Thread(()->{ try{ String url=base.endsWith("/")?base+"orange-ps1-memorycards.zip":base+"/orange-ps1-memorycards.zip";
                    java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
                    c.setConnectTimeout(10000); c.setReadTimeout(30000);
                    String auth=android.util.Base64.encodeToString(
                        (prefs.getString("dav_user","")+":"+prefs.getString("dav_pass","")).getBytes("UTF-8"),
                        android.util.Base64.NO_WRAP);
                    c.setRequestProperty("Authorization","Basic "+auth);
                    if(upload){ File zip=makeMemcardZip(); c.setRequestMethod("PUT"); c.setDoOutput(true);
                        c.setRequestProperty("Content-Type","application/zip");
                        try(OutputStream o=c.getOutputStream(); FileInputStream in=new FileInputStream(zip)){
                            byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
                        int code=c.getResponseCode(); if(code>=300)throw new Exception("HTTP "+code);
                    } else { c.setRequestMethod("GET"); int code=c.getResponseCode();
                        if(code>=300)throw new Exception("HTTP "+code); restoreZip(c.getInputStream()); }
                    runOnUiThread(()->Toast.makeText(this,upload?"Memory cards subidas ✓":"Memory cards bajadas ✓",Toast.LENGTH_LONG).show());
                }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"WebDAV memory cards error: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); })
            .setNegativeButton("Cancelar",null).show(); }
    // ---- Mapeo de mando físico ----
    static final String[] PAD_NAMES={"✕ Cruz","○ Círculo","□ Cuadrado","△ Triángulo","L1","R1","L2","R2","SELECT","START","▲ Arriba","▼ Abajo","◀ Izquierda","▶ Derecha","L3","R3"};
    static final int[] PAD_IDS={Native.CRUZ,Native.CIRCULO,Native.CUADRADO,Native.TRIANGULO,Native.L1,Native.R1,Native.L2,Native.R2,Native.SELECT,Native.START,Native.UP,Native.DOWN,Native.LEFT,Native.RIGHT,Native.L3,Native.R3};
    void gamepadMap(){ String[] items=new String[PAD_NAMES.length+1];
        for(int i=0;i<PAD_NAMES.length;i++){ int kc=prefs.getInt("map_"+PAD_IDS[i],-1);
            items[i]=PAD_NAMES[i]+"  →  "+(kc<0?"por defecto":KeyEvent.keyCodeToString(kc)); }
        items[PAD_NAMES.length]="↺ Restablecer mapeo";
        new AlertDialog.Builder(this).setTitle("🎮 Mapeo de mando").setItems(items,(d,w)->{
            if(w==PAD_NAMES.length){ SharedPreferences.Editor e=prefs.edit();
                for(int id:PAD_IDS)e.remove("map_"+id); e.apply();
                Toast.makeText(this,"Mapeo restablecido",Toast.LENGTH_SHORT).show(); gamepadMap(); return; }
            awaitingMap=PAD_IDS[w];
            Toast.makeText(this,"Pulsa en tu mando el botón para "+PAD_NAMES[w],Toast.LENGTH_LONG).show(); }).show(); }
    public boolean onKeyDown(int code,KeyEvent e){
        if(awaitingMap>=0){ if(code!=KeyEvent.KEYCODE_BACK){
                prefs.edit().putInt("map_"+awaitingMap,code).apply();
                Toast.makeText(this,"Asignado: "+KeyEvent.keyCodeToString(code),Toast.LENGTH_SHORT).show(); }
            awaitingMap=-1; gamepadMap(); return true; }
        return super.onKeyDown(code,e); }
    void webdavConfig(){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(40,20,40,0);
        EditText url=new EditText(this); url.setHint("URL carpeta WebDAV"); url.setText(prefs.getString("dav_url","")); box.addView(url);
        EditText user=new EditText(this); user.setHint("Usuario"); user.setText(prefs.getString("dav_user","")); box.addView(user);
        EditText pass=new EditText(this); pass.setHint("Contraseña"); pass.setInputType(0x81);
        pass.setText(prefs.getString("dav_pass","")); box.addView(pass);
        new AlertDialog.Builder(this).setTitle("⚙️ WebDAV").setView(box)
            .setPositiveButton("Guardar",(d,w)->{ prefs.edit().putString("dav_url",url.getText().toString().trim())
                .putString("dav_user",user.getText().toString().trim())
                .putString("dav_pass",pass.getText().toString()).apply(); refresh(); })
            .setNegativeButton("Cancelar",null).show(); }
    void webdav(boolean upload){ String base=prefs.getString("dav_url","");
        if(base.isEmpty()){ Toast.makeText(this,"Configura WebDAV primero",Toast.LENGTH_LONG).show(); return; }
        Toast.makeText(this,upload?"Subiendo respaldo…":"Bajando respaldo…",Toast.LENGTH_SHORT).show();
        new Thread(()->{ try{ String url=base.endsWith("/")?base+"orange-ps1-respaldo.zip":base+"/orange-ps1-respaldo.zip";
            java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(30000);
            String auth=android.util.Base64.encodeToString(
                (prefs.getString("dav_user","")+":"+prefs.getString("dav_pass","")).getBytes("UTF-8"),
                android.util.Base64.NO_WRAP);
            c.setRequestProperty("Authorization","Basic "+auth);
            if(upload){ File zip=makeBackupZip(); c.setRequestMethod("PUT"); c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/zip");
                try(OutputStream o=c.getOutputStream(); FileInputStream in=new FileInputStream(zip)){
                    byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
                int code=c.getResponseCode(); if(code>=300)throw new Exception("HTTP "+code);
            } else { c.setRequestMethod("GET"); int code=c.getResponseCode();
                if(code>=300)throw new Exception("HTTP "+code);
                restoreZip(c.getInputStream()); }
            runOnUiThread(()->{ Toast.makeText(this,upload?"Respaldo subido a WebDAV ✓":"Respaldo bajado de WebDAV ✓",Toast.LENGTH_LONG).show(); refresh(); });
        }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"WebDAV error: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    void joinRoom(){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(40,20,40,0);
        EditText ip=new EditText(this); ip.setHint("IP del anfitrión, ej. 192.168.1.20");
        ip.setText(prefs.getString("room_ip","")); box.addView(ip);
        EditText name=new EditText(this); name.setHint("Tu nombre en la sala");
        name.setText(prefs.getString("room_name","Jugador")); box.addView(name);
        EditText pass=new EditText(this); pass.setHint("Contraseña de la sala (si tiene)");
        pass.setInputType(0x81); box.addView(pass);
        CheckBox spec=new CheckBox(this); spec.setText("Entrar como espectador (solo ver y chatear)"); box.addView(spec);
        new AlertDialog.Builder(this).setTitle("👥 Unirse a sala WiFi").setView(box)
            .setMessage("Misma WiFi. El anfitrión crea la sala en su menú de partida y te da su IP y contraseña si puso una.")
            .setPositiveButton("Unirse",(d,w)->{ String v=ip.getText().toString().trim();
                if(v.isEmpty())return;
                String nm=name.getText().toString().trim(); if(nm.isEmpty())nm="Jugador";
                prefs.edit().putString("room_ip",v).putString("room_name",nm).apply();
                Intent i=new Intent(this,EmulatorActivity.class); i.putExtra("guestIp",v);
                i.putExtra("guestName",nm); i.putExtra("guestPass",pass.getText().toString());
                i.putExtra("spectator",spec.isChecked()); startActivity(i); })
            .setNegativeButton("Cancelar",null).show(); }

    void checkUpdate(boolean manual){
        long last=prefs.getLong("upd_check",0);
        if(!manual&&System.currentTimeMillis()-last<6L*3600*1000)return;
        prefs.edit().putLong("upd_check",System.currentTimeMillis()).apply();
        new Thread(()->{ try{
        java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(
            "https://api.github.com/repos/zakponeck/orange-ps1/releases/latest").openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(6000); c.setRequestProperty("User-Agent","OrangePS1");
        StringBuilder sb=new StringBuilder(); try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream()))){
            String l; while((l=r.readLine())!=null)sb.append(l); }
        org.json.JSONObject j=new org.json.JSONObject(sb.toString());
        String tag=j.optString("tag_name",""); String url=j.optString("html_url","");
        String notes=j.optString("body",""); if(notes.length()>500)notes=notes.substring(0,500)+"…";
        org.json.JSONArray assets=j.optJSONArray("assets");
        if(assets!=null) for(int i=0;i<assets.length();i++){ org.json.JSONObject a=assets.optJSONObject(i);
            if(a!=null&&a.optString("name","").endsWith(".apk")){ url=a.optString("browser_download_url",url); break; } }
        String cur="v"+appVersion(); final String dl=url, nt=notes;
        runOnUiThread(()->{ if(isFinishing()||isDestroyed())return;
            if(!tag.isEmpty()&&newer(tag,cur))
            new AlertDialog.Builder(this).setTitle("🍊 Actualización encontrada")
                .setMessage("Orange PS1 "+tag+" ya está disponible (tienes "+cur+").\n\n"+nt)
                .setPositiveButton("Descargar APK",(d,w)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(dl))))
                .setNegativeButton("Después",null).show();
            else if(manual) Toast.makeText(this,"✓ Ya estás al día ("+cur+")",Toast.LENGTH_LONG).show(); });
        }catch(Exception e){ if(manual) runOnUiThread(()->Toast.makeText(this,"No se pudo comprobar (sin conexión)",Toast.LENGTH_LONG).show()); } }).start(); }
}
