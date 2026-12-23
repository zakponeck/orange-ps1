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
        {0xFF0E1F16,0xFF18301F,0xFF3ED97E,0xFFB7F0C9},{0xFF24101C,0xFF3A1B2E,0xFFFF5C9E,0xFFFFC2D9}};
    static final String[] THEME_NAMES={"Naranja","Morado","Azul","Verde","Rosa"};
    static final String[] EXTS={".iso",".bin",".cue",".chd",".pbp",".img",".m3u",".mdf",".toc",".cbn",".exe",".zip"};
    File gamesDir, systemDir, saveDir, statesDir, coversDir, cheatsDir, baseDir;
    File pendingCover;
    LinearLayout sidebar, content; View scrim;
    boolean sidebarOpen=false;
    String filter="";
    int tab=0; //0 biblioteca 1 favoritos 2 ajustes 3 creditos
    SharedPreferences prefs;

    protected void onCreate(Bundle b){ super.onCreate(b);
        prefs=getSharedPreferences("orangeps1",MODE_PRIVATE);
        File base=getExternalFilesDir(null); if(base==null) base=getFilesDir(); baseDir=base;
        int[] th=THEMES[Math.min(prefs.getInt("theme",0),THEMES.length-1)];
        BG=th[0]; PANEL=th[1]; ORANGE=th[2]; GOLD=th[3];
        gamesDir=new File(base,"games"); systemDir=new File(base,"system");
        saveDir=new File(base,"saves"); statesDir=new File(base,"states");
        coversDir=new File(base,"covers"); cheatsDir=new File(base,"cheats");
        for(File f:new File[]{gamesDir,systemDir,saveDir,statesDir,coversDir,cheatsDir}) f.mkdirs();
        build(); checkUpdate(false);
    }
    protected void onResume(){ super.onResume(); if(content!=null) refresh(); }

    GradientDrawable grad(int c1,int c2,int r){ GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{c1,c2}); g.setCornerRadius(dp(Math.round(r*0.66f))); return g; }
    TextView tv(String s,int size,int color,boolean bold){ TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); if(bold)t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    Button btn(String s,boolean primary){ Button b=new Button(this); b.setText(s); b.setAllCaps(false); b.setTextColor(primary?0xFF1A0E00:TXT);
        b.setBackground(grad(primary?ORANGE:PANEL,primary?GOLD:0xFF2C2244,28)); b.setPadding(dp(14),dp(8),dp(14),dp(8)); b.setMinHeight(dp(44)); b.setMinimumHeight(dp(44)); b.setStateListAnimator(null); return b; }

    void build(){
        getWindow().setStatusBarColor(0xFF3A1C00); getWindow().setNavigationBarColor(BG);
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(BG);
        sidebar=new LinearLayout(this); sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setBackground(grad(0xFF241536,0xFF171024,0)); sidebar.setPadding(dp(11),dp(17),dp(11),dp(11));
        sidebar.setVisibility(View.GONE);
        TextView logo=tv("🍊 Orange\nPS1",24,ORANGE,true); sidebar.addView(logo);
        sidebar.addView(tv("PCSX ReARMed",12,MUT,false));
        String[] items={"🎮 Biblioteca","⭐ Favoritos","➕ Importar juego","💾 Importar BIOS","📊 Estadísticas","🏆 Logros","🗄 Respaldo y WebDAV","👥 Unirse a sala WiFi","⚙️ Ajustes","🔄 Buscar actualización","ℹ️ Créditos"};
        for(int i=0;i<items.length;i++){ final int k=i; Button b=btn(items[i],false);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=dp(8); b.setLayoutParams(lp);
            b.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            b.setOnClickListener(v->{ toggleSidebar(false);
                if(k==0){tab=0;refresh();} else if(k==1){tab=1;refresh();}
                else if(k==2) pickGames(); else if(k==3) pickBios();
                else if(k==4){tab=4;refresh();} else if(k==5){tab=5;refresh();}
                else if(k==6){tab=6;refresh();} else if(k==7) joinRoom();
                else if(k==8){tab=2;refresh();} else if(k==9) checkUpdate(true);
                else {tab=3;refresh();} });
            sidebar.addView(b); }
        LinearLayout main=new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        root.addView(main,new FrameLayout.LayoutParams(-1,-1));
        scrim=new View(this); scrim.setBackgroundColor(0xAA000000); scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v->toggleSidebar(false));
        root.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        root.addView(sidebar,new FrameLayout.LayoutParams(dp(270),-1,Gravity.LEFT));
        LinearLayout header=new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackground(grad(0xFF3A1C00,0xFF1D1430,0)); header.setPadding(dp(10),dp(11),dp(10),dp(11)); header.setGravity(Gravity.CENTER_VERTICAL);
        Button menu=btn("☰",true); menu.setOnClickListener(v->toggleSidebar(!sidebarOpen)); header.addView(menu);
        LinearLayout titles=new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL); titles.setPadding(dp(11),dp(0),dp(0),dp(0));
        titles.addView(tv("Orange PS1",26,TXT,true));
        titles.addView(tv(biosStatus(),13,GOLD,false));
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        Button imp=btn("➕ Juego",true); imp.setOnClickListener(v->pickGames()); header.addView(imp);
        main.addView(header);
        ScrollView scroll=new ScrollView(this);
        content=new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(dp(11),dp(11),dp(11),dp(24));
        scroll.addView(content); main.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.setOnApplyWindowInsetsListener((v,ins)->{
            int l=ins.getSystemWindowInsetLeft(),t=ins.getSystemWindowInsetTop(),
                r=ins.getSystemWindowInsetRight(),b=ins.getSystemWindowInsetBottom();
            header.setPadding(dp(10)+l,dp(10)+t,dp(10)+r,dp(10));
            content.setPadding(dp(12)+l,dp(12),dp(12)+r,dp(28)+b);
            sidebar.setPadding(dp(11)+l,dp(17)+t,dp(11),dp(11)+b);
            return ins; });
        setContentView(root); root.requestApplyInsets(); refresh();
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    void toggleSidebar(boolean open){ sidebarOpen=open; sidebar.setVisibility(open?View.VISIBLE:View.GONE);
        if(scrim!=null) scrim.setVisibility(open?View.VISIBLE:View.GONE); }
    public void onBackPressed(){ if(sidebarOpen) toggleSidebar(false); else super.onBackPressed(); }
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
        if(tab==4){ stats(); return; } if(tab==5){ achievements(); return; } if(tab==6){ backup(); return; }
        String last=prefs.getString("lastGame","");
        if(tab==0 && !last.isEmpty() && new File(last).exists()){
            Button cont=btn("▶ Continuar: "+pretty(new File(last)),true);
            cont.setOnClickListener(v->play(new File(last)));
            content.addView(cont,new LinearLayout.LayoutParams(-1,dp(58))); spacer(14); }
        EditText search=new EditText(this); search.setHint("Buscar juego…"); search.setText(filter);
        search.setTextColor(TXT); search.setHintTextColor(MUT); search.setBackground(grad(PANEL,0xFF2C2244,24)); search.setPadding(dp(17),dp(11),dp(17),dp(11));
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
            t.setPadding(dp(6),dp(18),dp(6),dp(6)); listBox.addView(t); }
        else listBox.addView(tv(shown+" juego(s) · "+biosStatus(),13,MUT,false));
    }
    /** Color estable por juego: la misma carátula genérica siempre se ve igual. */
    int tint(File f,float v){ int h=(f.getName().hashCode()&0x7fffffff)%360;
        return Color.HSVToColor(new float[]{h,.60f,v}); }
    String initials(File f){ String[] w=pretty(f).split("\\s+"); StringBuilder sb=new StringBuilder();
        for(String x:w){ if(x.isEmpty())continue; char c=x.charAt(0);
            if(Character.isLetterOrDigit(c)){ sb.append(Character.toUpperCase(c)); if(sb.length()>=2)break; } }
        return sb.length()==0?"PS":sb.toString(); }
    String fmt(File f){ String n=f.getName(); int i=n.lastIndexOf('.'); return i>0?n.substring(i+1).toUpperCase(Locale.ROOT):"?"; }
    TextView chip(String s,int bg,int fg){ TextView t=tv(s,10,fg,true); t.setPadding(dp(6),dp(2),dp(6),dp(2));
        GradientDrawable g=new GradientDrawable(); g.setColor(bg); g.setCornerRadius(dp(8)); t.setBackground(g); return t; }
    View roundIcon(String s,boolean primary,int size,View.OnClickListener l){
        TextView t=tv(s,primary?18:20,primary?0xFF1A0E00:GOLD,true); t.setGravity(Gravity.CENTER);
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            primary?new int[]{ORANGE,GOLD}:new int[]{0x00000000,0x00000000});
        g.setShape(GradientDrawable.OVAL); if(!primary) g.setStroke(dp(1),0x55FFFFFF); t.setBackground(g);
        t.setOnClickListener(l); t.setClickable(true); t.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));
        return t; }
    View card(File f,Set<String> favs){
        LinearLayout c=new LinearLayout(this); c.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable cbg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{PANEL,0xFF1B1530});
        cbg.setCornerRadius(dp(18)); cbg.setStroke(dp(1),0x22FFFFFF); c.setBackground(cbg);
        c.setPadding(dp(10),dp(10),dp(10),dp(10)); c.setGravity(Gravity.CENTER_VERTICAL);
        c.setElevation(dp(2));
        GradientDrawable round=new GradientDrawable(); round.setCornerRadius(dp(14));
        File coverFile=new File(coversDir,f.getName()+".png");
        View cover;
        Bitmap bm=coverFile.exists()?BitmapFactory.decodeFile(coverFile.getAbsolutePath()):null;
        if(bm!=null){ ImageView iv=new ImageView(this); iv.setImageBitmap(bm); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            round.setColor(0xFF000000); iv.setBackground(round); cover=iv; }
        else{ TextView t=tv(initials(f),26,0xFFFFFFFF,true); t.setGravity(Gravity.CENTER);
            t.setShadowLayer(dp(2),0,dp(1),0x88000000);
            round=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{tint(f,.85f),tint(f,.45f)});
            round.setCornerRadius(dp(14)); t.setBackground(round); cover=t; }
        cover.setClipToOutline(true); cover.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        c.addView(cover,new LinearLayout.LayoutParams(dp(78),dp(78)));
        LinearLayout info=new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(dp(12),0,dp(4),0);
        TextView title=tv(pretty(f),17,TXT,true); title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);
        LinearLayout chips=new LinearLayout(this); chips.setOrientation(LinearLayout.HORIZONTAL); chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(0,dp(5),0,0);
        chips.addView(chip(fmt(f),0x33FFFFFF,TXT));
        TextView sz=tv(size(f),11,MUT,false); sz.setPadding(dp(8),0,0,0); chips.addView(sz);
        long played=prefs.getLong("play_"+f.getName(),0);
        if(played>0){ TextView pl=tv("· "+(played/60000)+" min",11,GOLD,false); pl.setPadding(dp(6),0,0,0); chips.addView(pl); }
        info.addView(chips);
        c.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        final boolean isFav=favs.contains(f.getName());
        TextView fav=tv(isFav?"★":"☆",22,isFav?GOLD:MUT,false); fav.setGravity(Gravity.CENTER);
        fav.setContentDescription(isFav?"Quitar de favoritos":"Marcar favorito");
        fav.setOnClickListener(v->{ Set<String> st=new HashSet<>(prefs.getStringSet("favs",new HashSet<>()));
            if(st.contains(f.getName()))st.remove(f.getName()); else st.add(f.getName());
            prefs.edit().putStringSet("favs",st).apply(); refreshListOnly(); });
        c.addView(fav,new LinearLayout.LayoutParams(dp(40),dp(48)));
        View play=roundIcon("▶",true,48,v->play(f)); play.setContentDescription("Jugar "+pretty(f));
        c.addView(play);
        c.setOnClickListener(v->play(f));
        c.setOnLongClickListener(v->{ gameMenu(f); return true; });
        return c;
    }
    void gameMenu(File f){ new AlertDialog.Builder(this).setTitle(pretty(f))
        .setItems(new String[]{"▶ Jugar","🖼 Portada online (a pedido)","🖼 Portada desde archivo","🎩 Trucos GameShark","🎛 Ajustes de este juego","🗑 Borrar juego (conserva estados)","ℹ️ Ruta"},(d,w)->{
            if(w==0)play(f);
            else if(w==1)onlineCover(f);
            else if(w==2){ pendingCover=f; Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("image/*"); startActivityForResult(i,12); }
            else if(w==3)cheatsMenu(f);
            else if(w==4)perGameMenu(f);
            else if(w==5) new AlertDialog.Builder(this).setTitle("¿Borrar "+pretty(f)+"?")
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
        choice("Filtro de pantalla", "filter", new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"});
        toggle("Rebobinar (guardar puntos cada 2 s)", "rewind", true, "En el menú de partida: ⏪ Rebobinar.");
        Button theme=btn("🎨 Tema: "+THEME_NAMES[Math.min(prefs.getInt("theme",0),4)],false);
        theme.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Tema").setItems(THEME_NAMES,(d,w)->{
            prefs.edit().putInt("theme",w).apply(); recreate(); }).show());
        content.addView(theme,new LinearLayout.LayoutParams(-1,dp(54))); spacer(10);
        Button bios=btn("💾 Importar BIOS propia",true); bios.setOnClickListener(v->pickBios()); content.addView(bios); spacer(10);
        content.addView(tv(biosStatus()+"\nCarpeta: "+systemDir.getAbsolutePath(),13,MUT,false));
    }
    void toggle(String label,String key,boolean def,String sub){
        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(grad(PANEL,0xFF2C2244,24)); row.setPadding(dp(12),dp(10),dp(12),dp(10));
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
        content.addView(tv("Orange PS1 v1.2.0\n\nDiseño y app: zakponeck\nvargvikernes05@gmail.com\n\nNúcleo de emulación: PCSX ReARMed (proyecto libretro, GPL-2.0). Licencia completa en los archivos de la app.\n\nSin juegos ni BIOS incluidos: importa tu BIOS (scph1001.bin, scph5501.bin…) y tus juegos propios en ISO, BIN/CUE, CHD, PBP o M3U multidisco.\n\nControles: △ ○ ✕ □, L1/L2/R1/R2, sticks DualShock, Reiniciar visible, 10 estados, memory card y cambio de disco.",16,TXT,false)); }

    void pickGames(){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true); startActivityForResult(i,10); }
    void pickBios(){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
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


    boolean newer(String a,String b){ try{
        String[] x=a.replace("v","").split("\\."), y=b.replace("v","").split("\\.");
        for(int i=0;i<3;i++){ int xi=i<x.length?Integer.parseInt(x[i]):0, yi=i<y.length?Integer.parseInt(y[i]):0;
            if(xi!=yi)return xi>yi; } }catch(Exception e){} return false; }
    void saveCover(File game,Bitmap bmp)throws Exception{ if(bmp==null)throw new Exception("imagen");
        int w=240,h=Math.max(1,bmp.getHeight()*240/bmp.getWidth());
        Bitmap scaled=Bitmap.createScaledBitmap(bmp,w,h,true);
        try(FileOutputStream o=new FileOutputStream(new File(coversDir,game.getName()+".png"))){
            scaled.compress(Bitmap.CompressFormat.PNG,100,o); } }
    void onlineCover(File f){ Toast.makeText(this,"Buscando portada online…",Toast.LENGTH_SHORT).show();
        new Thread(()->{ String[] names={pretty(f),f.getName().replaceAll("\\.[^.]+$","")};
            for(String name:names){ try{
                String enc=java.net.URLEncoder.encode(name,"UTF-8").replace("+","%20");
                java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(
                    "https://thumbnails.libretro.com/Sony%20-%20PlayStation/Named_Boxarts/"+enc+".png").openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setRequestProperty("User-Agent","OrangePS1");
                if(c.getResponseCode()==200){ Bitmap bmp=BitmapFactory.decodeStream(c.getInputStream());
                    if(bmp!=null){ saveCover(f,bmp);
                        runOnUiThread(()->{ Toast.makeText(this,"Portada encontrada ✓",Toast.LENGTH_LONG).show(); refresh(); }); return; } }
            }catch(Exception e){} }
            runOnUiThread(()->Toast.makeText(this,"Sin portada online para ese nombre. Usa portada desde archivo.",Toast.LENGTH_LONG).show());
        }).start(); }
    void cheatsMenu(File f){ List<Cheats.Cheat> list=Cheats.load(cheatsDir,f.getName());
        String[] items=new String[list.size()+1];
        for(int i=0;i<list.size();i++) items[i]=(list.get(i).on?"✅ ":"⬜ ")+list.get(i).name;
        items[list.size()]="➕ Agregar truco GameShark";
        new AlertDialog.Builder(this).setTitle("🎩 Trucos · "+pretty(f)).setItems(items,(d,w)->{
            if(w==list.size()) addCheat(f);
            else new AlertDialog.Builder(this).setTitle(list.get(w).name)
                .setMessage(list.get(w).code)
                .setPositiveButton(list.get(w).on?"Desactivar":"Activar",(a,b)->{
                    list.get(w).on=!list.get(w).on; Cheats.save(cheatsDir,f.getName(),list); cheatsMenu(f); })
                .setNegativeButton("Borrar",(a,b)->{ list.remove(w); Cheats.save(cheatsDir,f.getName(),list); cheatsMenu(f); })
                .setNeutralButton("Cerrar",null).show();
        }).show(); }
    void addCheat(File f){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(24),dp(12),dp(24),dp(0));
        EditText name=new EditText(this); name.setHint("Nombre, ej. Vida infinita"); box.addView(name);
        EditText code=new EditText(this); code.setHint("Código GameShark, ej. 80012345 00FF"); box.addView(code);
        new AlertDialog.Builder(this).setTitle("➕ Truco GameShark").setView(box)
            .setPositiveButton("Guardar",(d,w)->{ String n=name.getText().toString().trim(), c=code.getText().toString().trim();
                if(n.isEmpty()||c.isEmpty()){ Toast.makeText(this,"Falta nombre o código",Toast.LENGTH_LONG).show(); return; }
                List<Cheats.Cheat> list=Cheats.load(cheatsDir,f.getName());
                list.add(new Cheats.Cheat(n,c,true)); Cheats.save(cheatsDir,f.getName(),list);
                Toast.makeText(this,"Truco guardado y activado",Toast.LENGTH_SHORT).show(); cheatsMenu(f); })
            .setNegativeButton("Cancelar",null).show(); }
    void perGameMenu(File f){ String g=f.getName();
        String[] labels={"Mejora 2x","Saltar frames","Sticks visibles","Tamaño controles","Mando"};
        String[] keys={"enhance","frameskip","sticks","ctrlsize","pad"};
        String[] items=new String[labels.length];
        for(int i=0;i<labels.length;i++){ int v=prefs.getInt("pg_"+keys[i]+"_"+g,-1);
            items[i]=labels[i]+": "+(v<0?"Global":(i<3?(v==1?"Sí":"No"):String.valueOf(v))); }
        new AlertDialog.Builder(this).setTitle("🎛 Ajustes · "+pretty(f)).setItems(items,(d,w)->{
            int v=prefs.getInt("pg_"+keys[w]+"_"+g,-1); int max=w<3?1:2;
            v++; if(v>max)v=-1; prefs.edit().putInt("pg_"+keys[w]+"_"+g,v).apply(); perGameMenu(f); })
            .setPositiveButton("Listo",null).show(); }
    long totalPlayed(){ long t=0; for(File f:games()) t+=prefs.getLong("play_"+f.getName(),0); return t; }
    void stats(){ content.addView(tv("📊 Estadísticas",24,TXT,true)); spacer(10);
        List<File> gs=games(); File best=null; long bestMs=0;
        for(File f:gs){ long ms=prefs.getLong("play_"+f.getName(),0); if(ms>bestMs){bestMs=ms;best=f;} }
        int states=0; File[] sf=statesDir.listFiles(); if(sf!=null)states=sf.length;
        int covers=0; File[] cf=coversDir.listFiles(); if(cf!=null)covers=cf.length;
        int cheats=0; for(File f:gs) cheats+=Cheats.load(cheatsDir,f.getName()).size();
        String s="Juegos en biblioteca: "+gs.size()
            +"\nFavoritos: "+prefs.getStringSet("favs",new HashSet<>()).size()
            +"\nTiempo jugado total: "+(totalPlayed()/60000)+" min"
            +"\nMás jugado: "+(best==null?"—":pretty(best)+" ("+(bestMs/60000)+" min)")
            +"\nEstados guardados: "+states+"\nPortadas: "+covers+"\nTrucos GameShark: "+cheats
            +"\nCapturas/GIF/MP4: "+prefs.getInt("captures",0)
            +"\n"+biosStatus();
        content.addView(tv(s,17,TXT,false)); }
    void achievements(){ content.addView(tv("🏆 Logros locales",24,TXT,true)); spacer(10);
        long mins=totalPlayed()/60000; int gs=games().size();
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
        content.addView(tv("Logros solo locales, sin cuentas ni servidor.",13,MUT,false)); }
    boolean hasCheat(){ for(File f:games()) if(!Cheats.load(cheatsDir,f.getName()).isEmpty())return true; return false; }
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
                if(name.contains("..")||name.startsWith("/"))continue;
                File dst=new File(baseDir,name);
                String canon=dst.getCanonicalPath();
                if(!canon.startsWith(baseDir.getCanonicalPath()))continue;
                dst.getParentFile().mkdirs();
                try(FileOutputStream o=new FileOutputStream(dst)){ int r; while((r=z.read(buf))>0)o.write(buf,0,r); }
                n++; } }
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
            else try(InputStream in=getContentResolver().openInputStream(u);
                      OutputStream o=new FileOutputStream(new File(saveDir,name))){
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
            runOnUiThread(()->Toast.makeText(this,"Memory card importada ✓",Toast.LENGTH_LONG).show());
        }catch(Exception e){ runOnUiThread(()->Toast.makeText(this,"Error: "+e.getMessage(),Toast.LENGTH_LONG).show()); } }).start(); }
    void webdavConfig(){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(24),dp(12),dp(24),dp(0));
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
    void joinRoom(){ EditText ip=new EditText(this); ip.setHint("IP del anfitrión, ej. 192.168.1.20");
        ip.setText(prefs.getString("room_ip",""));
        new AlertDialog.Builder(this).setTitle("👥 Unirse a sala WiFi").setView(ip)
            .setMessage("Misma WiFi. El anfitrión crea la sala en su menú de partida y te da su IP.")
            .setPositiveButton("Unirse",(d,w)->{ String v=ip.getText().toString().trim();
                if(v.isEmpty())return; prefs.edit().putString("room_ip",v).apply();
                Intent i=new Intent(this,EmulatorActivity.class); i.putExtra("guestIp",v); startActivity(i); })
            .setNegativeButton("Cancelar",null).show(); }

    void checkUpdate(boolean manual){ new Thread(()->{ try{
        java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(
            "https://api.github.com/repos/zakponeck/orange-ps1/releases/latest").openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(6000); c.setRequestProperty("User-Agent","OrangePS1");
        StringBuilder sb=new StringBuilder(); try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream()))){
            String l; while((l=r.readLine())!=null)sb.append(l); }
        org.json.JSONObject j=new org.json.JSONObject(sb.toString());
        String tag=j.optString("tag_name",""); String url=j.optString("html_url","");
        String cur="v1.1.0";
        runOnUiThread(()->{ if(!tag.isEmpty()&&newer(tag,cur))
            new AlertDialog.Builder(this).setTitle("🍊 Actualización encontrada")
                .setMessage("Orange PS1 "+tag+" ya está disponible.")
                .setPositiveButton("Descargar",(d,w)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))))
                .setNegativeButton("Después",null).show();
            else if(manual) Toast.makeText(this,"✓ Ya estás al día (v1.1.0)",Toast.LENGTH_LONG).show(); });
        }catch(Exception e){ if(manual) runOnUiThread(()->Toast.makeText(this,"No se pudo comprobar (sin conexión)",Toast.LENGTH_LONG).show()); } }).start(); }
}
