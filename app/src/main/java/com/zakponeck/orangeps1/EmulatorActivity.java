package com.zakponeck.orangeps1;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.nio.*;
import java.util.*;

public class EmulatorActivity extends Activity {
    File game, systemDir, saveDir, statesDir;
    volatile boolean running=false, paused=false, menuOpen=false, emuStarted=false, lifecyclePaused=false;
    String gameUri; android.os.ParcelFileDescriptor gameFd;
    final List<android.os.ParcelFileDescriptor> trackFds=new ArrayList<>(); File tempCue;
    File zipTempDir; String loadPathOverride;
    boolean cueCacheFallback=false; // ya se reintento CUE multitrack desde cache temporal
    final java.util.concurrent.ConcurrentLinkedQueue<Runnable> nativeQueue=new java.util.concurrent.ConcurrentLinkedQueue<>();
    final boolean[] guestSlots=new boolean[4];
    java.util.concurrent.ExecutorService guestSender, frameSender;
    Thread emuThread; AudioTrack audio;
    Bitmap bitmap; Bitmap[] bitmaps=new Bitmap[2]; int bmpIdx=0; ByteBuffer frameBuf; int failedFrameBytes=0;
    long frameTargetNs=16666667L; int ctrlDp=62, stickDp=92;
    ImageView screen; TextView hud;
    SharedPreferences prefs; Vibrator vib;
    int speed=1; long startMs; int frames=0, emuFrames=0; long fpsMs;
    long audioWrittenFrames=0; int audioCapFrames=4096; boolean perfLight=false; int perfProfile=2;
    Bitmap[] scaledBitmaps=new Bitmap[2]; final Paint scalePaint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.DITHER_FLAG);
    static final int REQ_DISC=20;
    static final int MAX_FRAME_BYTES=1280*1024*2; // coincide con los límites del puente nativo
    static final int MAX_WIFI_CLIENTS=8, MAX_WIFI_LINE_CHARS=256, WIFI_HELLO_TIMEOUT_MS=5000;
    File cheatsDir; boolean guest=false; String guestIp=null;
    final ArrayDeque<byte[]> rewindBuf=new ArrayDeque<>();
    volatile byte[] pendingState=null; long frameCount=0;
    volatile List<Bitmap> gifFrames=null; volatile Mp4Recorder mp4=null; volatile int mp4Left=0;
    ServerSocket server; final List<Socket> guests=new CopyOnWriteArrayList<>();
    final AtomicInteger roomConnections=new AtomicInteger();
    final Map<Socket,Integer> guestPort=new ConcurrentHashMap<>();
    final Map<Socket,String> guestName=new ConcurrentHashMap<>();
    String roomName="Sala Orange", roomPass="", myName="Jugador", guestPass=""; boolean spectator=false;
    Socket guestSocket; PrintWriter guestOut; volatile boolean netRun=false;
    View filterView;
    FrameLayout rootView; View drawerScrim; LinearLayout drawer; LinearLayout drawerItems;
    boolean drawerOpen=false, drawerDragOpening=false; long lastFrameSeq=-1; long nextDeadlineNs=0;
    // Ocultar/mostrar boton por boton (Editar controles). El boton de menu
    // nunca se registra aqui: no se puede ocultar.
    final LinkedHashMap<String,View> ctrlViews=new LinkedHashMap<>();
    final LinkedHashMap<String,String> ctrlLabels=new LinkedHashMap<>();
    boolean editGhost=false;

    protected void onCreate(Bundle b){ super.onCreate(b);
        prefs=getSharedPreferences("orangeps1",MODE_PRIVATE);
        vib=(Vibrator)getSystemService(VIBRATOR_SERVICE);
        guestIp=getIntent().getStringExtra("guestIp"); guest=guestIp!=null;
        if(getIntent().getStringExtra("guestName")!=null)myName=getIntent().getStringExtra("guestName");
        if(getIntent().getStringExtra("guestPass")!=null)guestPass=getIntent().getStringExtra("guestPass");
        spectator=getIntent().getBooleanExtra("spectator",false);
        game=new File(guest?"sala-wifi":getIntent().getStringExtra("game"));
        gameUri=getIntent().getStringExtra("gameUri");
        File base=getExternalFilesDir(null); if(base==null)base=getFilesDir();
        systemDir=new File(base,"system"); saveDir=new File(base,"saves"); statesDir=new File(base,"states");
        cheatsDir=new File(base,"cheats");
        for(File f:new File[]{systemDir,saveDir,statesDir,cheatsDir})f.mkdirs();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideBars();
        buildUi(); if(guest) startGuest();
        else if(gameUri!=null&&gameUri.contains("|ZIP|")) startZipGame();
        else startEmu();
    }
    void hideBars(){ getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE); }
    public void onWindowFocusChanged(boolean f){ super.onWindowFocusChanged(f); if(f)hideBars(); }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    int ctrl(){ return ctrlDp; }
    void computeCtrl(){ int s=intPref("ctrlsize",0); int want=s==1?72:(s==2?52:62);
        int wDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int hDp=(int)(getResources().getDisplayMetrics().heightPixels/getResources().getDisplayMetrics().density);
        // En vertical estrecho, cruceta+botones (6 botones) deben caber sin encimarse
        int fit=(wDp-28)/6;
        ctrlDp=Math.max(42,Math.min(want,fit));
        stickDp=wDp<hDp?Math.max(60,Math.min(72,wDp/5)):78;
        if(prefs.getInt("ctrlstyle",0)==8)stickDp=Math.min(128,stickDp+42); }
    boolean boolPref(String k,boolean def){ int v=prefs.getInt("pg_"+k+"_"+game.getName(),-1);
        return v<0?prefs.getBoolean(k,def):v==1; }
    int intPref(String k,int def){ int v=prefs.getInt("pg_"+k+"_"+game.getName(),-1);
        return v<0?prefs.getInt(k,def):v; }

    void applyAspect(){ if(screen==null)return; int a=prefs.getInt("aspect",0);
        screen.setScaleType(a==1?ImageView.ScaleType.FIT_XY:a==2?ImageView.ScaleType.CENTER:ImageView.ScaleType.FIT_CENTER); }
    void buildUi(){ computeCtrl(); ctrlViews.clear(); ctrlLabels.clear();
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        screen=new ImageView(this); applyAspect();
        root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        filterView=new View(this){ Paint scanPaint, vigPaint; int builtMode=-1,builtW=0,builtH=0;
            protected void onDraw(Canvas cv){ super.onDraw(cv);
            int mode=guest?prefs.getInt("filter",0):(perfLight()?0:(prefs.getInt("pg_filter_"+game.getName(),-1)>=0?intPref("filter",0):((profile()>=3&&profile()!=4)?1:intPref("filter",0)))); if(mode==0)return;
            if(mode!=builtMode||getWidth()!=builtW||getHeight()!=builtH){
                builtMode=mode; builtW=getWidth(); builtH=getHeight();
                int step=mode==3?3:4;
                Bitmap tile=Bitmap.createBitmap(1,step,Bitmap.Config.ARGB_8888);
                tile.setPixel(0,0,mode==2?0x55000000:0x33000000);
                scanPaint=new Paint(); scanPaint.setShader(new BitmapShader(tile,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT));
                vigPaint=null;
                if(mode==1||mode==2){ vigPaint=new Paint();
                    vigPaint.setShader(new RadialGradient(getWidth()/2f,getHeight()/2f,
                        Math.max(getWidth(),getHeight())*0.75f,0x00000000,0x66000000,Shader.TileMode.CLAMP)); } }
            cv.drawRect(0,0,getWidth(),getHeight(),scanPaint);
            if(vigPaint!=null) cv.drawRect(0,0,getWidth(),getHeight(),vigPaint); } };
        root.addView(filterView,new FrameLayout.LayoutParams(-1,-1));
        hud=new TextView(this); hud.setTextColor(0xFFFFC24D); hud.setTextSize(13);
        hud.setBackgroundColor(0x66000000); hud.setPadding(14,6,14,6);
        hud.setSingleLine(true); hud.setEllipsize(android.text.TextUtils.TruncateAt.END); hud.setMaxWidth(dp(300));
        FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL); hp.topMargin=dp(8);
        root.addView(hud,hp);
        Button menu=roundBtn("☰",0xCCFF7A00); menu.setOnClickListener(v->{ if(drawerOpen)closeDrawer(); else showMenu(); });
        FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.TOP|Gravity.RIGHT); mp.setMargins(0,dp(10),dp(12),0);
        root.addView(menu,mp);
        // L/R alineados en la misma fila y altura, con hueco entre botones
        LinearLayout topL=new LinearLayout(this); topL.addView(shoulderBtn("L2",Native.L2,"l2"));
        View gapL=new View(this); gapL.setLayoutParams(new LinearLayout.LayoutParams(dp(6),1)); topL.addView(gapL);
        topL.addView(shoulderBtn("L1",Native.L1,"l1"));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT); lp.setMargins(dp(12),dp(12),0,0); root.addView(topL,lp);
        LinearLayout topR=new LinearLayout(this); topR.addView(shoulderBtn("R1",Native.R1,"r1"));
        View gapR=new View(this); gapR.setLayoutParams(new LinearLayout.LayoutParams(dp(6),1)); topR.addView(gapR);
        topR.addView(shoulderBtn("R2",Native.R2,"r2"));
        FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT); rp.setMargins(0,dp(12),dp(76),0); root.addView(topR,rp);
        int wDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int hDp=(int)(getResources().getDisplayMetrics().heightPixels/getResources().getDisplayMetrics().density);
        boolean landscape=wDp>hDp;
        int cluster=clusterSize();
        int clusterBottom=landscape?86:118;
        root.addView(dpad(),bottomParams(Gravity.LEFT,12,clusterBottom));
        root.addView(faceButtons(),bottomParams(Gravity.RIGHT,12,clusterBottom));
        LinearLayout ss=new LinearLayout(this); ss.addView(holdBtn("SELECT",Native.SELECT,"select","SELECT"));
        View gapS=new View(this); gapS.setLayoutParams(new LinearLayout.LayoutParams(dp(10),1)); ss.addView(gapS);
        ss.addView(holdBtn("START",Native.START,"start","START"));
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin=dp(landscape?16:30); root.addView(ss,sp);
        if(boolPref("sticks",true)){
            int side=landscape?12+cluster+14:16;
            int sb=landscape?16:14;
            FrameLayout.LayoutParams s1=bottomParams(Gravity.LEFT,side,sb); s1.width=dp(stickDp); s1.height=dp(stickDp);
            root.addView(stick(0,"L3","stick_l","Stick izquierdo (L3)"),s1);
            FrameLayout.LayoutParams s2=bottomParams(Gravity.RIGHT,side,sb); s2.width=dp(stickDp); s2.height=dp(stickDp);
            root.addView(stick(1,"R3","stick_r","Stick derecho (R3)"),s2);
        }
        buildDrawer(root);
        rootView=root;
        setContentView(root);
    }
    FrameLayout.LayoutParams bottomParams(int grav,int side,int bottom){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|grav);
        if(grav==Gravity.LEFT)p.leftMargin=dp(side); else p.rightMargin=dp(side); p.bottomMargin=dp(bottom); return p; }
    int clusterSize(){ return dp(ctrl())+2*dp((int)(ctrl()*0.68f)); }
    Button shoulderBtn(String s,int id,String key){ Button b=holdBtn(s,id,key,s);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(50),dp(50))); b.setTextSize(15); return b; }
    View diamond(String up,int upId,String left,int leftId,String right,int rightId,String down,int downId,
            String[] keys,String[] names){
        FrameLayout f=new FrameLayout(this); int size=clusterSize(); int off=dp((int)(ctrl()*0.68f));
        f.setLayoutParams(new FrameLayout.LayoutParams(size,size));
        String[] labels={up,left,right,down}; int[] ids={upId,leftId,rightId,downId};
        int[][] pos={{off,0},{0,off},{2*off,off},{off,2*off}};
        for(int i=0;i<4;i++){ Button b=holdBtn(labels[i],ids[i],keys[i],names[i]);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(ctrl()),dp(ctrl()));
            p.leftMargin=pos[i][0]; p.topMargin=pos[i][1]; f.addView(b,p); }
        return f; }
    void buildDrawer(FrameLayout root){
        drawerScrim=new View(this); drawerScrim.setBackgroundColor(0x88000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(v->closeDrawer());
        root.addView(drawerScrim,new FrameLayout.LayoutParams(-1,-1));
        drawer=new LinearLayout(this); drawer.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xFF2A1B4A,0xFF171024});
        drawer.setBackground(bg); drawer.setPadding(dp(14),dp(16),dp(14),dp(16));
        TextView title=new TextView(this); title.setText("☰ Menú"); title.setTextColor(0xFFFFC24D);
        title.setTextSize(18); title.setTypeface(Typeface.DEFAULT_BOLD); drawer.addView(title);
        TextView hint=new TextView(this); hint.setText("Desliza → o toca fuera para cerrar");
        hint.setTextColor(0xFFB9AED6); hint.setTextSize(12); hint.setPadding(0,dp(2),0,dp(10)); drawer.addView(hint);
        ScrollView scroll=new ScrollView(this); drawerItems=new LinearLayout(this);
        drawerItems.setOrientation(LinearLayout.VERTICAL); scroll.addView(drawerItems);
        drawer.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        int wDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int dw=dp(Math.min(320,Math.max(240,wDp-70)));
        FrameLayout.LayoutParams dpms=new FrameLayout.LayoutParams(dw,-1,Gravity.RIGHT);
        drawer.setLayoutParams(dpms); drawer.setVisibility(View.GONE);
        root.addView(drawer);
        // Arrastre del propio cajón para cerrarlo deslizando a la derecha
        final float[] dragX={0}; final boolean[] dragging={false};
        drawer.setOnTouchListener((v,e)->{ int act=e.getActionMasked();
            if(act==MotionEvent.ACTION_DOWN){ dragX[0]=e.getRawX(); dragging[0]=false; return false; }
            if(act==MotionEvent.ACTION_MOVE){ float dx=e.getRawX()-dragX[0];
                if(dx>dp(12))dragging[0]=true;
                if(dragging[0]){ drawer.setTranslationX(Math.max(0,dx)); return true; } return false; }
            if(act==MotionEvent.ACTION_UP||act==MotionEvent.ACTION_CANCEL){
                if(dragging[0]){ if(drawer.getTranslationX()>drawer.getWidth()/3f)closeDrawer();
                    else drawer.animate().translationX(0).setDuration(160).start();
                    dragging[0]=false; return true; } }
            return false; });
        // Franja del borde derecho: deslizar ← abre el menú sin tocar ☰
        View edge=new View(this);
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(dp(18),-1,Gravity.RIGHT); ep.topMargin=dp(96); ep.bottomMargin=dp(180);
        edge.setLayoutParams(ep); root.addView(edge);
        final float[] edgeX={0}; final boolean[] edgeDrag={false};
        edge.setOnTouchListener((v,e)->{ int act=e.getActionMasked();
            if(drawerOpen)return false;
            if(act==MotionEvent.ACTION_DOWN){ edgeX[0]=e.getRawX(); edgeDrag[0]=false; return true; }
            if(act==MotionEvent.ACTION_MOVE){ float dx=edgeX[0]-e.getRawX();
                if(dx>dp(18)&&!edgeDrag[0]){ edgeDrag[0]=true; drawerDragOpening=true; showMenu(); drawerDragOpening=false; }
                if(edgeDrag[0]){ float w=drawer.getWidth()>0?drawer.getWidth():dp(300);
                    drawer.setTranslationX(Math.max(0,w-dx)); return true; } return true; }
            if(act==MotionEvent.ACTION_UP||act==MotionEvent.ACTION_CANCEL){
                if(edgeDrag[0]){ float w=drawer.getWidth()>0?drawer.getWidth():dp(300);
                    if(drawer.getTranslationX()<w*0.66f)animateDrawerOpen();
                    else closeDrawer();
                    edgeDrag[0]=false; } return true; }
            return true; });
    }
    void openDrawerVisual(boolean fromDrag){
        drawerOpen=true; drawerScrim.setVisibility(View.VISIBLE); drawer.setVisibility(View.VISIBLE);
        if(drawerDragOpening){ drawer.setTranslationX(drawer.getWidth()>0?drawer.getWidth():dp(300)); }
        else if(!fromDrag){ drawer.post(()->{ drawer.setTranslationX(drawer.getWidth());
            drawer.animate().translationX(0).setDuration(200).start(); }); }
        else drawer.setTranslationX(drawer.getWidth()>0?drawer.getWidth():dp(300));
    }
    void animateDrawerOpen(){ drawerOpen=true; drawerScrim.setVisibility(View.VISIBLE);
        drawer.setVisibility(View.VISIBLE);
        drawer.animate().translationX(0).setDuration(180).start(); }
    void closeDrawer(){ if(!drawerOpen&&drawer.getVisibility()!=View.VISIBLE)return;
        drawerOpen=false; menuOpen=false; syncPause();
        float w=drawer.getWidth()>0?drawer.getWidth():dp(300);
        drawer.animate().translationX(w).setDuration(180)
            .withEndAction(()->{ drawer.setVisibility(View.GONE); drawerScrim.setVisibility(View.GONE);
                drawer.setTranslationX(0); }).start(); }
    void hideDrawerKeepPause(){ drawerOpen=false; drawer.setVisibility(View.GONE);
        drawerScrim.setVisibility(View.GONE); drawer.setTranslationX(0); }
    int ctrlStyle(){ return Math.max(0,Math.min(8,prefs.getInt("ctrlstyle",0))); }
    int styleColor(){ boolean op=prefs.getBoolean("ctrl_opaque",false);
        int[] c={0x99332255,0xCCFF7A00,0xCC9A9A9A,0xAA7B2FFF,0x882EA6FF,0xAA1E7A46,0xAAFF5C9E,0xCCB8860B,0x99332255};
        int col=c[ctrlStyle()]; return op?(col|0xFF000000):col; }
    int styleText(){ return (ctrlStyle()==2||ctrlStyle()==7)?Color.BLACK:Color.WHITE; }
    Button roundBtn(String s,int color){ Button b=new Button(this); b.setText(s); b.setTextColor(Color.WHITE);
        b.setTextSize(17); b.setTypeface(Typeface.DEFAULT_BOLD); b.setAllCaps(false);
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(color); g.setStroke(2,0x88FFFFFF);
        b.setBackground(g); b.setPadding(0,0,0,0); return b; }
    Button styleBtn(String s){ Button b=roundBtn(s,styleColor()); b.setTextColor(styleText());
        if(ctrlStyle()==7){ android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
            g.setColor(styleColor()); g.setCornerRadius(dp(12)); g.setStroke(3,0xFFFFD700); b.setBackground(g); }
        else if(ctrlStyle()==1){ android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(styleColor());
            g.setStroke(3,0xFFFFFFFF); b.setBackground(g); }
        return b; }
    Button holdBtn(String s,int id,String key,String name){ Button b=styleBtn(s); regCtrl(key,name,b);
        b.setContentDescription("Botón "+s);
        int w=s.length()>2?dp(74):dp(ctrl()); int h=s.length()>2?dp(40):dp(ctrl());
        b.setLayoutParams(new LinearLayout.LayoutParams(w,h));
        final java.util.Set<Integer> ids=new java.util.HashSet<>();
        b.setOnTouchListener((v,e)->{ int act=e.getActionMasked();
            int pid=e.getPointerId(e.getActionIndex());
            if(act==MotionEvent.ACTION_DOWN||act==MotionEvent.ACTION_POINTER_DOWN){
                if(ids.add(pid)&&ids.size()==1){ v.setAlpha(0.55f);
                    if(guest)sendGuest("B "+id+" 1"); else Native.setButton(id,true); buzz(); } }
            else if(act==MotionEvent.ACTION_MOVE){
                int i=e.findPointerIndex(pid); if(i<0)return true;
                boolean inside=e.getX(i)>=-dp(14)&&e.getY(i)>=-dp(14)
                    &&e.getX(i)<=v.getWidth()+dp(14)&&e.getY(i)<=v.getHeight()+dp(14);
                boolean was=!ids.isEmpty();
                if(inside)ids.add(pid); else ids.remove(pid);
                if(was!=!ids.isEmpty()){ v.setAlpha(ids.isEmpty()?1f:0.55f);
                    if(guest)sendGuest("B "+id+(ids.isEmpty()?" 0":" 1"));
                    else Native.setButton(id,!ids.isEmpty()); } }
            else if(act==MotionEvent.ACTION_UP||act==MotionEvent.ACTION_POINTER_UP){
                if(ids.remove(pid)&&ids.isEmpty()){ v.setAlpha(1f);
                    if(guest)sendGuest("B "+id+" 0"); else Native.setButton(id,false); } }
            else if(act==MotionEvent.ACTION_CANCEL){ ids.clear(); v.setAlpha(1f);
                if(guest)sendGuest("B "+id+" 0"); else Native.setButton(id,false); }
            return true; }); return b; }
    // --- Ocultar/mostrar boton por boton ---
    // Persistencia por juego (misma clave en vertical y horizontal, y con
    // cualquier estilo de controles). Oculto = INVISIBLE + deshabilitado:
    // no se dibuja, no recibe toques y conserva su sitio y tamano exactos,
    // asi que al mostrarlo vuelve tal cual estaba, sin mover a los demas.
    Set<String> hiddenCtrls(){ Set<String> out=new LinkedHashSet<>();
        String v=prefs.getString("hidden_ctrls_"+game.getName(),"");
        if(v!=null&&!v.isEmpty()) for(String k:v.split(",")) if(!k.isEmpty())out.add(k);
        return out; }
    void saveHiddenCtrls(Set<String> h){
        prefs.edit().putString("hidden_ctrls_"+game.getName(),String.join(",",h)).apply(); }
    void regCtrl(String key,String name,View v){ ctrlViews.put(key,v); ctrlLabels.put(key,name);
        applyCtrlVisibility(key); }
    void applyCtrlVisibility(String key){ View v=ctrlViews.get(key); if(v==null)return;
        boolean hid=hiddenCtrls().contains(key);
        if(hid&&editGhost){ v.setVisibility(View.VISIBLE); v.setAlpha(0.25f); v.setEnabled(false); }
        else if(hid){ v.setVisibility(View.INVISIBLE); v.setAlpha(1f); v.setEnabled(false); }
        else { v.setVisibility(View.VISIBLE); v.setAlpha(1f); v.setEnabled(true); } }
    void applyAllCtrlVisibility(){ for(String k:new ArrayList<>(ctrlViews.keySet()))applyCtrlVisibility(k); }
    void editControlsDialog(){
        editGhost=true; applyAllCtrlVisibility(); // fantasmas al 25%, sin toques
        LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18),dp(10),dp(18),dp(6));
        TextView head=new TextView(this); head.setTextSize(15); head.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(head);
        TextView note=new TextView(this); note.setTextSize(13);
        note.setText("Toca un botón para ocultarlo o mostrarlo. Los ocultos se ven como fantasma mientras editas, no reciben toques jugando y al mostrarlos vuelven a su sitio y tamaño exactos. Se guarda por juego (vertical y horizontal). El botón ☰ Menú nunca se oculta.");
        note.setPadding(0,dp(4),0,dp(10)); box.addView(note);
        final Map<String,Button> toggles=new LinkedHashMap<>();
        Runnable refreshHead=()->head.setText("Ocultos: "+hiddenCtrls().size()+" de "+ctrlLabels.size()+" botones");
        Button showAll=new Button(this); showAll.setText("👁 Mostrar todos"); showAll.setAllCaps(false);
        showAll.setOnClickListener(v->{ saveHiddenCtrls(new LinkedHashSet<>()); applyAllCtrlVisibility();
            for(Button tb:toggles.values())tb.setText("👁 Visible"); refreshHead.run(); });
        box.addView(showAll,new LinearLayout.LayoutParams(-1,dp(48)));
        for(Map.Entry<String,String> e:ctrlLabels.entrySet()){ final String key=e.getKey();
            LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0,dp(3),0,dp(3));
            TextView lab=new TextView(this); lab.setText(e.getValue()); lab.setTextSize(16);
            row.addView(lab,new LinearLayout.LayoutParams(0,-2,1));
            Button tb=new Button(this); tb.setAllCaps(false);
            tb.setText(hiddenCtrls().contains(key)?"🚫 Oculto":"👁 Visible");
            tb.setOnClickListener(v->{ Set<String> h=hiddenCtrls();
                if(h.contains(key))h.remove(key); else h.add(key);
                saveHiddenCtrls(h); applyCtrlVisibility(key);
                tb.setText(h.contains(key)?"🚫 Oculto":"👁 Visible"); refreshHead.run(); });
            toggles.put(key,tb);
            row.addView(tb,new LinearLayout.LayoutParams(dp(128),dp(48)));
            box.addView(row); }
        refreshHead.run();
        ScrollView scroll=new ScrollView(this); scroll.addView(box);
        new AlertDialog.Builder(this).setTitle("✏️ Editar controles").setView(scroll)
            .setPositiveButton("Listo",null)
            .setOnDismissListener(d->{ editGhost=false; applyAllCtrlVisibility();
                if(!guest){ menuOpen=false; syncPause(); } })
            .show(); }
    public void onConfigurationChanged(android.content.res.Configuration c){
        super.onConfigurationChanged(c);
        boolean wasDrawer=drawerOpen; drawerOpen=false;
        buildUi(); // realinea controles a la nueva orientacion; ocultos persisten
        if(screen!=null&&bitmap!=null)screen.setImageBitmap(bitmap);
        if(wasDrawer)showMenu(); }
    void buzz(){ if(prefs.getBoolean("vibrate",true)&&vib!=null) vib.vibrate(18); }
    View dpad(){ return diamond("▲",Native.UP,"◀",Native.LEFT,"▶",Native.RIGHT,"▼",Native.DOWN,
        new String[]{"up","left","right","down"},
        new String[]{"Cruceta ▲ Arriba","Cruceta ◀ Izquierda","Cruceta ▶ Derecha","Cruceta ▼ Abajo"}); }
    View faceButtons(){ return diamond("△",Native.TRIANGULO,"□",Native.CUADRADO,"○",Native.CIRCULO,"✕",Native.CRUZ,
        new String[]{"triangle","square","circle","cross"},
        new String[]{"△ Triángulo","□ Cuadrado","○ Círculo","✕ Cruz"}); }
    View stick(final int index,String label,String key,String name){ final TextView t=new TextView(this); regCtrl(key,name,t); t.setText(label); t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER); t.setTextSize(15); t.setTypeface(Typeface.DEFAULT_BOLD);
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(styleColor()); g.setStroke(3,0xAAFFFFFF); t.setBackground(g);
        t.setTextColor(styleText());
        t.setLayoutParams(new FrameLayout.LayoutParams(dp(stickDp),dp(stickDp)));
        final int l3=index==0?Native.L3:Native.R3;
        final int[] activePid={-1};
        t.setOnTouchListener((v,e)->{ float cx=v.getWidth()/2f, cy=v.getHeight()/2f;
            int act0=e.getActionMasked();
            if(act0==MotionEvent.ACTION_DOWN||act0==MotionEvent.ACTION_POINTER_DOWN){
                if(activePid[0]!=-1)return true;
                activePid[0]=e.getPointerId(e.getActionIndex()); }
            else if(act0==MotionEvent.ACTION_CANCEL) activePid[0]=-1;
            else if((act0==MotionEvent.ACTION_UP||act0==MotionEvent.ACTION_POINTER_UP)
                    &&e.getPointerId(e.getActionIndex())!=activePid[0]) return true;
            else if(act0==MotionEvent.ACTION_MOVE&&activePid[0]!=-1
                    &&e.findPointerIndex(activePid[0])<0) return true;
            int pidx=activePid[0]==-1?e.getActionIndex():Math.max(0,e.findPointerIndex(activePid[0]));
            float dx=(e.getX(pidx)-cx)/cx, dy=(e.getY(pidx)-cy)/cy;
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&Math.abs(dx)<0.3f&&Math.abs(dy)<0.3f){
                if(guest)sendGuest("B "+l3+" 1"); else Native.setButton(l3,true); buzz(); }
            if(Math.abs(dx)<0.12f)dx=0; if(Math.abs(dy)<0.12f)dy=0;
            if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL
                    ||e.getActionMasked()==MotionEvent.ACTION_POINTER_UP){ activePid[0]=-1;
                if(guest){sendGuest("A "+index+" 0 0");sendGuest("B "+l3+" 0");}
                else {Native.setAnalog(0,index,0,0);Native.setButton(l3,false);} }
            else if(guest)sendGuest("A "+index+" "+(int)(clamp(dx)*32767)+" "+(int)(clamp(dy)*32767));
            else Native.setAnalog(0,index,(int)(clamp(dx)*32767),(int)(clamp(dy)*32767));
            return true; }); return t; }
    float clamp(float v){ return Math.max(-1,Math.min(1,v)); }

    // Perfiles (por juego manda; si no, el global):
    // 1 Equilibrado C75, 2 Ligero ePSXe, 3 Calidad 2x+CRT,
    // 4 Ultra ligero 256 MB, 5 720p suave 60, 6 1080p suave 60.
    // Honesto: PCSX ReARMed renderiza maximo 2x NEON; 720/1080 es
    // presentacion suave (supersampling bilineal), no render nativo 1080p.
    int profile(){ int p=prefs.getInt("profile_"+game.getName(),0);
        if(p>0)return Math.min(p,6);
        p=prefs.getInt("perf_profile",-1); if(p>=1)return Math.min(p,6);
        return prefs.getBoolean("perf_epsxe",true)?2:1; }
    boolean perfLight(){ int p=profile(); return p==2||p==4; }
    String profileShort(){ return new String[]{"","Equilibrado","Ligero","Calidad 2x","256 MB","720p","1080p"}[profile()]; }
    int presentationHeight(){ int p=profile(); return p==5?720:(p==6?1080:0); }
    void applyOptions(){
        perfProfile=profile(); perfLight=perfLight();
        boolean ultra=perfProfile==4, hd=perfProfile>=5;
        Native.setCoreOption("pcsx_rearmed_bios","auto");
        Native.setCoreOption("pcsx_rearmed_drc","enabled");
        Native.setCoreOption("pcsx_rearmed_psxclock","auto");
        Native.setCoreOption("pcsx_rearmed_cd_readahead",ultra?"4":(perfLight?"32":(hd?"16":"12")));
        Native.setCoreOption("pcsx_rearmed_gpu_thread_rendering","auto");
        // SPU en hilo apagado siempre (defecto del nucleo): el hilo SPU puede
        // perder/glitchear el audio XA/CD-DA de menus e historia.
        Native.setCoreOption("pcsx_rearmed_spu_thread","disabled");
        Native.setCoreOption("pcsx_rearmed_spu_reverb",perfLight?"disabled":"enabled");
        // OJO semantica real verificada en el codigo del nucleo (cdrom.c):
        // Config.Cdda/Config.Xa son banderas de APAGADO (1 = no reproducir
        // CD-DA / saltar decodificacion XA; 0 = musica ON, es el defecto).
        // La opcion "enabled" pone esas banderas a 0 = musica de menu e
        // historia ON. "disabled" las pone a 1 y deja solo efectos SPU
        // (cursor) sin musica: ese fue el bug de v1.10.0/v1.11.0.
        Native.setCoreOption("pcsx_rearmed_nocdaudio","enabled");
        Native.setCoreOption("pcsx_rearmed_noxadecoding","enabled");
        Native.setCoreOption("pcsx_rearmed_spu_interpolation",perfLight?"simple":"gaussian");
        Native.setCoreOption("pcsx_rearmed_scale_hires",perfLight?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_neon_enhancement_enable",((perfProfile==3||hd)||(perfProfile==1&&boolPref("enhance",false)))?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_dithering",(!perfLight&&boolPref("dither",true))?"enabled":"disabled");
        boolean fs=perfLight||hd||boolPref("frameskip",false); // auto: solo salta si el audio se queda sin datos (meta 60 FPS)
        Native.setCoreOption("pcsx_rearmed_frameskip_type",fs?"auto":"disabled"); // solo si el audio se queda sin datos, no por umbral
        Native.setCoreOption("pcsx_rearmed_frameskip_threshold","33");
        Native.setCoreOption("pcsx_rearmed_frameskip_interval","1");
        Native.setCoreOption("pcsx_rearmed_multitap",prefs.getBoolean("multitap",false)?"ports 1 and 2":"disabled");
        int region=prefs.getInt("region",0);
        Native.setCoreOption("pcsx_rearmed_region",region==1?"NTSC":(region==2?"PAL":"auto"));
        Native.setCoreOption("pcsx_rearmed_memcard1","shared");
        Native.setCoreOption("pcsx_rearmed_memcard2","shared");
    }
    // ZIP sin duplicar: solo este juego (y sus hermanos CUE/BIN) se
    // descomprime a cache temporal; se borra al salir. Nada queda en datos.
    void startZipGame(){ hud.setText("📦 Abriendo ZIP sin duplicar…");
        new Thread(()->{ try{ File f=extractZipTemp();
                loadPathOverride=f.getAbsolutePath();
                runOnUiThread(this::startEmu);
            }catch(Exception e){ runOnUiThread(()->{ toast("No se pudo abrir el ZIP: "+e.getMessage()
                +". Revisa que tu ZIP original siga en su carpeta."); finish(); }); } }).start(); }
    File extractZipTemp()throws Exception{
        int cut=gameUri.indexOf("|ZIP|");
        Uri zu=Uri.parse(gameUri.substring(0,cut)); String entry=gameUri.substring(cut+5);
        File root=new File(getCacheDir(),"zipgame"); root.mkdirs();
        zipTempDir=new File(root,"g"+System.currentTimeMillis()); zipTempDir.mkdirs();
        File target=null; long total=0; byte[] buf=new byte[1<<16];
        try(InputStream in=getContentResolver().openInputStream(zu);
            java.util.zip.ZipInputStream z=new java.util.zip.ZipInputStream(in)){
            java.util.zip.ZipEntry e;
            while((e=z.getNextEntry())!=null){ if(e.isDirectory())continue;
                String base=new File(e.getName()).getName();
                String l=base.toLowerCase(Locale.ROOT); boolean good=false;
                for(String x:MainActivity.EXTS) if(l.endsWith(x)){good=true;break;}
                if(!good){ z.closeEntry(); continue; }
                File dst=new File(zipTempDir,base);
                try(OutputStream out=new FileOutputStream(dst)){ int n;
                    while((n=z.read(buf))>0){ total+=n;
                        if(total>8L*1024*1024*1024)throw new Exception("ZIP demasiado grande");
                        out.write(buf,0,n); } }
                if(e.getName().equals(entry))target=dst;
                z.closeEntry(); } }
        if(target==null)throw new Exception("juego no encontrado dentro del ZIP");
        // Si el ZIP trae BIN+CUE, cargar el CUE: es el que define las pistas
        // CD de musica; el BIN suelto pierde la musica de menu/historia.
        if(target.getName().toLowerCase(Locale.ROOT).endsWith(".bin")){
            File cue=new File(zipTempDir,target.getName().substring(0,target.getName().length()-4)+".cue");
            if(cue.exists())target=cue; }
        return target; }
    String readCueText(Uri u){ try(InputStream in=getContentResolver().openInputStream(u);
            java.io.ByteArrayOutputStream bo=new java.io.ByteArrayOutputStream()){
            byte[] b=new byte[8192]; int n,t=0; while(in!=null&&(n=in.read(b))>0){ t+=n; if(t>262144)return null; bo.write(b,0,n); }
            return bo.toString("UTF-8"); }catch(Exception e){ return null; } }
    void deleteTree(File f){ if(f==null||!f.exists())return;
        if(f.isDirectory()){ File[] fs=f.listFiles(); if(fs!=null)for(File c:fs)deleteTree(c); }
        f.delete(); }
    // Respaldo CUE multitrack: si abrir en sitio por descriptor SAF falla
    // (algunas tarjetas SD no dejan reabrir /proc/self/fd/N), se copian SOLO
    // el CUE y sus pistas a la cache temporal con sus nombres reales, se
    // juega desde ahi con la musica CD completa y se borra al salir. La
    // biblioteca sigue sin duplicar: nada queda en datos de la app.
    void startCueCacheFallback(){
        hud.setText("🎵 Preparando CUE multitrack en cache temporal…");
        toast("🎵 No abrio en sitio: preparo el CUE y sus pistas en cache temporal (se borra al salir, tu carpeta no se toca)");
        new Thread(()->{ try{ File f=extractCueCacheTemp();
                loadPathOverride=f.getAbsolutePath();
                runOnUiThread(this::startEmu);
            }catch(Exception e){ runOnUiThread(()->{ toast("No se pudo preparar el CUE multitrack: "+e.getMessage()
                +". Revisa que la carpeta descomprimida siga en su sitio y tenga espacio libre."); finish(); }); } }).start(); }
    File extractCueCacheTemp()throws Exception{
        String txt=readCueText(Uri.parse(gameUri)); if(txt==null)throw new Exception("no se pudo leer el CUE");
        Map<String,String> uris=CueMap.load(this,gameUri);
        if(uris.isEmpty())throw new Exception("CUE sin pistas enlazadas; vuelve a elegir la carpeta sin copiar");
        // nombres reales tal como los referencia el CUE (FILE "...")
        Map<String,String> real=new HashMap<>();
        for(String ref:CueMap.fileRefs(txt)) real.put(ref.toLowerCase(Locale.ROOT),ref);
        File root=new File(getCacheDir(),"cuegame"); root.mkdirs();
        // limpiar temporales viejos de sesiones anteriores
        File[] old=root.listFiles();
        if(old!=null)for(File f:old) if(f.isDirectory())deleteTree(f);
        zipTempDir=new File(root,"g"+System.currentTimeMillis()); zipTempDir.mkdirs();
        long total=0; byte[] buf=new byte[1<<16];
        for(Map.Entry<String,String> e:uris.entrySet()){
            String name=real.get(e.getKey());
            if(name==null)name=new File(e.getKey()).getName();
            File dst=new File(zipTempDir,name);
            try(InputStream in=getContentResolver().openInputStream(Uri.parse(e.getValue()));
                OutputStream out=new FileOutputStream(dst)){
                if(in==null)throw new Exception("sin acceso a "+name);
                int n; while((n=in.read(buf))>0){ total+=n;
                    if(total>8L*1024*1024*1024)throw new Exception("juego demasiado grande");
                    out.write(buf,0,n); } } }
        // CUE original con sus FILE de nombre real, junto a las pistas
        File cue=new File(zipTempDir,game.getName());
        try(OutputStream os=new FileOutputStream(cue)){ os.write(txt.getBytes("UTF-8")); }
        return cue; }
    void startEmu(){
        String core=new File(getApplicationInfo().nativeLibraryDir,"libpcsx.so").getAbsolutePath();
        applyOptions();
        if(!Native.loadCore(core,systemDir.getAbsolutePath(),saveDir.getAbsolutePath())){
            toast("No se pudo cargar el núcleo PCSX"); finish(); return; }
        applyOptions();
        String loadPath=loadPathOverride!=null?loadPathOverride:game.getAbsolutePath();
        // BIN con CUE hermano: cargar el CUE para que suenen las pistas CD
        // (musica de menu/historia). BIN suelto sin CUE: avisar claro.
        if(loadPath.toLowerCase(Locale.ROOT).endsWith(".bin")){
            File cue=new File(loadPath.substring(0,loadPath.length()-4)+".cue");
            if(cue.exists())loadPath=cue.getAbsolutePath();
            else if(gameUri==null||loadPathOverride!=null)
                toast("⚠ BIN sin su CUE: la música CD (menú/historia) puede no sonar. Añade el juego como BIN+CUE juntos o en CHD."); }
        else if(gameUri!=null&&loadPathOverride==null
                &&game.getName().toLowerCase(Locale.ROOT).endsWith(".bin"))
            toast("⚠ BIN sin copiar y sin CUE: la música CD (menú/historia) puede no sonar. Mejor BIN+CUE en ZIP o CHD.");
        boolean cueInPlace=loadPathOverride==null&&gameUri!=null&&!gameUri.contains("|ZIP|")
            &&game.getName().toLowerCase(Locale.ROOT).endsWith(".cue");
        if(cueInPlace){ // CUE sin copiar: CUE temporal con FILE -> /proc/self/fd/N de cada pista
            try{ String txt=readCueText(Uri.parse(gameUri)); if(txt==null)throw new Exception("no se pudo leer el CUE");
                Map<String,String> uris=CueMap.load(this,gameUri); Map<String,String> paths=new HashMap<>();
                for(Map.Entry<String,String> e:uris.entrySet()){
                    android.os.ParcelFileDescriptor pf=getContentResolver().openFileDescriptor(Uri.parse(e.getValue()),"r");
                    if(pf==null)throw new Exception("sin acceso a "+e.getKey());
                    trackFds.add(pf); paths.put(e.getKey(),"/proc/self/fd/"+pf.getFd()); }
                String out=CueMap.rewrite(txt,paths); if(out==null)throw new Exception("faltan pistas del CUE");
                File cd=new File(getCacheDir(),"cuegame"); cd.mkdirs();
                tempCue=new File(cd,"c"+System.currentTimeMillis()+".cue");
                try(OutputStream os=new FileOutputStream(tempCue)){ os.write(out.getBytes("UTF-8")); }
                loadPath=tempCue.getAbsolutePath();
                int nAud=0; for(String ln:out.split("\n")) if(ln.contains("AUDIO"))nAud++;
                toast("🎵 CUE enlazado: "+paths.size()+" archivo(s), "+nAud+" pista(s) de audio");
            }catch(Exception e){ toast("No se pudo abrir el CUE sin copiar ("+e.getMessage()
                +"). Vuelve a añadir la carpeta con 🗂 Elegir carpeta sin copiar.");
                Native.unload(); finish(); return; } }
        else if(loadPathOverride==null&&gameUri!=null){ // sin copiar: se lee en sitio por el descriptor SAF
            try{ gameFd=getContentResolver().openFileDescriptor(Uri.parse(gameUri),"r");
                if(gameFd==null)throw new Exception("sin acceso");
                loadPath="/proc/self/fd/"+gameFd.getFd();
            }catch(Exception e){ toast("Sin acceso al archivo sin copiar. Vuelve a añadirlo desde 📂 Añadir sin copiar.");
                Native.unload(); finish(); return; } }
        // CUE local huerfano: avisar la causa real (faltan Track BIN)
        if(loadPathOverride==null&&gameUri==null&&loadPath.toLowerCase(Locale.ROOT).endsWith(".cue")){
            try{ File cf=new File(loadPath);
                String txt=new String(java.nio.file.Files.readAllBytes(cf.toPath()),"UTF-8");
                Set<String> have=new HashSet<>(); File[] fs=cf.getParentFile().listFiles();
                if(fs!=null)for(File f:fs)have.add(f.getName().toLowerCase(Locale.ROOT));
                List<String> miss=CueMap.missing(txt,have);
                if(!miss.isEmpty()){ toast("🎵 Faltan "+miss.size()+" pista(s) BIN de este CUE. Vuelve a la biblioteca y toca Jugar para elegir la carpeta completa sin copiar.");
                    Native.unload(); finish(); return; }
            }catch(Exception ignored){} }
        if(!Native.loadGame(loadPath)){
            // CUE multitrack sin copiar que el nucleo rechazo en sitio:
            // reintentar una vez desde cache temporal con nombres reales.
            if(cueInPlace&&!cueCacheFallback){ cueCacheFallback=true;
                Native.unload(); startCueCacheFallback(); return; }
            toast(gameUri!=null?"No se pudo abrir en sitio. Revisa que el archivo/ZIP original siga en su carpeta."
                :"No se pudo abrir el juego. Revisa BIOS y formato (ISO/BIN+CUE/CHD/PBP).");
            Native.unload(); finish(); return; }
        int pad=intPref("pad",0);
        Native.setControllerDevice(0,pad==1?Native.DEV_STANDARD:(pad==2?Native.DEV_ANALOG:Native.DEV_DUALSHOCK));
        frameBuf=ByteBuffer.allocateDirect((perfProfile==4?640*512:1280*1024)*2).order(ByteOrder.nativeOrder());
        int rate=Native.sampleRate(); if(rate<8000)rate=44100;
        int min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        audio=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,Math.max(min,perfProfile==4?8192:(perfProfile>=5?32768:16384)),AudioTrack.MODE_STREAM);
        int fx=Native.fpsX100(); if(fx>1000&&fx<24000)frameTargetNs=100000000000L/fx;
        try{ audioCapFrames=Math.max(512,audio.getBufferSizeInFrames()); }catch(Exception ex){}
        audio.play(); running=true; emuStarted=true; startMs=System.currentTimeMillis(); fpsMs=startMs;
        emuThread=new Thread(this::loop); emuThread.start();
        nativeQueue.add(()->{ int n=Cheats.apply(cheatsDir,game.getName());
            if(n>0)runOnUiThread(()->toast("🎩 "+n+" truco(s) activo(s)")); });
        toast("▶ "+game.getName()+" · Perfil "+profileShort());
    }
    void loop(){ short[] abuf=new short[4096];
        while(running){ if(paused){ try{Thread.sleep(80);}catch(Exception e){} continue; }
            long t0=System.nanoTime();
            Runnable act; while((act=nativeQueue.poll())!=null) act.run();
            if(pendingState!=null){ boolean okS=Native.unserialize(pendingState); pendingState=null;
                if(!okS)runOnUiThread(()->toast("No se pudo cargar ese estado (incompatible o dañado)")); }
            if(audio!=null&&speed==1){ long head=audio.getPlaybackHeadPosition()&0xFFFFFFFFL;
                long buffered=audioWrittenFrames-head; if(buffered<0)buffered=0; if(buffered>audioCapFrames)buffered=audioCapFrames;
                int occ=(int)(buffered*100/Math.max(1,audioCapFrames));
                Native.setAudioOccupancy(occ,occ<15); }
            else Native.setAudioOccupancy(100,false);
            for(int i=0;i<speed;i++) Native.runFrame();
            frameCount++;
            int rwEvery=perfProfile==4?1800:(perfLight?600:(perfProfile>=5?900:180));
            int rwMax=perfProfile==4?3:(perfProfile>=5?6:10);
            if(prefs.getBoolean("rewind",true)&&frameCount%rwEvery==0){ byte[] st=Native.serialize();
                if(st!=null){ synchronized(rewindBuf){ rewindBuf.addLast(st);
                    while(rewindBuf.size()>rwMax)rewindBuf.removeFirst(); } } }
            int wh=Native.copyFrame(frameBuf); int w=wh&0xFFFF,h=(wh>>16)&0xFFFF;
            long frameBytes=(long)w*h*2;
            boolean frameReady=w>0&&h>0&&frameBytes<=MAX_FRAME_BYTES;
            if(frameReady&&frameBytes>frameBuf.capacity()){
                int required=(int)frameBytes;
                if(required==failedFrameBytes)frameReady=false;
                else try{ frameBuf=ByteBuffer.allocateDirect(required).order(ByteOrder.nativeOrder());
                    failedFrameBytes=0; Native.copyFrame(frameBuf);
                }catch(OutOfMemoryError e){ failedFrameBytes=required; frameReady=false; }
            }
            long seq=Native.frameSeq(); boolean newFrame=seq!=lastFrameSeq; lastFrameSeq=seq;
            emuFrames+=speed; if(newFrame)frames+=speed;
            if(frameReady&&newFrame){ bmpIdx^=1;
                if(bitmaps[bmpIdx]==null||bitmaps[bmpIdx].getWidth()!=w||bitmaps[bmpIdx].getHeight()!=h)
                    bitmaps[bmpIdx]=Bitmap.createBitmap(w,h,Bitmap.Config.RGB_565);
                bitmap=bitmaps[bmpIdx];
                frameBuf.rewind(); bitmap.copyPixelsFromBuffer(frameBuf);
                Bitmap shown=bitmap;
                int targetH=presentationHeight();
                if(targetH>0&&h<targetH){ int targetW=Math.min(1920,Math.max(w,w*targetH/h));
                    if(scaledBitmaps[bmpIdx]==null||scaledBitmaps[bmpIdx].getWidth()!=targetW||scaledBitmaps[bmpIdx].getHeight()!=targetH)
                        scaledBitmaps[bmpIdx]=Bitmap.createBitmap(targetW,targetH,Bitmap.Config.RGB_565);
                    shown=scaledBitmaps[bmpIdx];
                    new Canvas(shown).drawBitmap(bitmap,null,new Rect(0,0,targetW,targetH),scalePaint); }
                final Bitmap bmp=shown; runOnUiThread(()->screen.setImageBitmap(bmp));
                if(gifFrames!=null&&frameCount%6==0){ gifFrames.add(Bitmap.createScaledBitmap(bmp,320,240,true));
                    if(gifFrames.size()>=50) finishGif(); }
                if(mp4!=null&&frameCount%3==0){ mp4.offer(Bitmap.createScaledBitmap(bmp,Mp4Recorder.W,Mp4Recorder.H,true));
                    if(--mp4Left<=0) finishMp4(); }
                if(!guests.isEmpty()&&frameCount%4==0){ final Bitmap snap=bmp.copy(Bitmap.Config.ARGB_8888,false);
                    if(frameSender==null)frameSender=java.util.concurrent.Executors.newSingleThreadExecutor();
                    if(((java.util.concurrent.ThreadPoolExecutor)frameSender).getQueue().isEmpty())
                        frameSender.execute(()->sendFrameToGuests(snap)); else snap.recycle(); } }
            int n; while((n=Native.drainAudio(abuf))>0) if(audio!=null){ int aw=speed>1?audio.write(abuf,0,n,AudioTrack.WRITE_NON_BLOCKING):audio.write(abuf,0,n); if(aw>0)audioWrittenFrames+=aw/2; }
            long now=System.currentTimeMillis();
            if(now-fpsMs>=1000){ final int fps=emuFrames; final int uniq=frames; emuFrames=0; frames=0; fpsMs=now;
                // FPS = velocidad de emulacion; unicos = frames nuevos del juego
                // (muchos menus/juegos PS1 dibujan 30 unicos a velocidad completa).
                runOnUiThread(()->hud.setText(fps+" FPS ("+uniq+" únicos) · "+profileShort()+" · "+game.getName())); }
            // Pacing por deadline absoluto: el redondeo de sleep no se acumula
            // (antes cada frame dormia de mas y el juego iba lento aunque el
            // contador de vueltas dijera 59 FPS).
            if(speed==1){ long nowNs=System.nanoTime();
                if(nextDeadlineNs==0||nextDeadlineNs<nowNs-frameTargetNs*2)nextDeadlineNs=nowNs;
                nextDeadlineNs+=frameTargetNs;
                long waitNs=nextDeadlineNs-System.nanoTime();
                if(waitNs>0)try{Thread.sleep(waitNs/1000000,(int)(waitNs%1000000));}catch(Exception e){}
            } else nextDeadlineNs=0;
        } }
    void clearButtons(){ for(int i=0;i<16;i++)Native.setButton(i,false);
        Native.setAnalog(0,0,0,0); Native.setAnalog(0,1,0,0); }
    void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }

    void showMenu(){
        String[] items;
        if(guest){ items=new String[]{"▶ Seguir","✏️ Editar controles (ocultar/mostrar botón por botón)","💬 Chat de la sala","🚪 Salir de la sala"}; }
        else { menuOpen=true; clearButtons(); syncPause();
        items=new String[]{"↺ Reiniciar juego","⏪ Rebobinar ~10 s","💾 Guardar estado","📂 Cargar estado","💿 Cambiar disco (reinicia el juego)",
            "⏩ Velocidad: "+speed+"x","🎩 Trucos GameShark","📺 Filtro: "+new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"}[Math.max(0,Math.min(intPref("filter",0),3))],
            "🖥 Aspecto: "+new String[]{"Original","Pantalla completa","Centrado"}[Math.max(0,Math.min(prefs.getInt("aspect",0),2))],
            "🎮 Estilo de controles: "+MainActivity.CTRL_STYLES[ctrlStyle()],
            "✏️ Editar controles (ocultar/mostrar botón por botón)",
            "📸 Captura","📤 Captura y compartir","🎞 Grabar GIF 5 s","🎬 Grabar MP4 10 s",
            server==null?"👥 Crear sala WiFi (2-4 + espectadores)":"👥 Sala activa: "+guests.size()+" en sala",
            "💬 Chat de la sala","▶ Seguir jugando","🚪 Salir"}; }
        drawerItems.removeAllViews();
        TextView gt=new TextView(this); gt.setText(guest?"👥 Sala WiFi":game.getName());
        gt.setTextColor(0xFFF5F0FF); gt.setTextSize(14); gt.setTypeface(Typeface.DEFAULT_BOLD);
        gt.setPadding(dp(6),0,dp(6),dp(8)); drawerItems.addView(gt);
        for(int i=0;i<items.length;i++){ final int w=i;
            Button b=new Button(this); b.setText(items[i]); b.setAllCaps(false);
            b.setTextColor(0xFFF5F0FF); b.setTextSize(15); b.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
            g.setColor(0xFF2C2244); g.setCornerRadius(dp(14)); b.setBackground(g);
            b.setPadding(dp(14),dp(10),dp(14),dp(10)); b.setMinHeight(dp(50));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(v->{ hideDrawerKeepPause();
                if(guest){ if(w==1)editControlsDialog(); else if(w==2)chatDialog(); else if(w==3)finish(); }
                else onMenuItem(w); });
            drawerItems.addView(b); }
        openDrawerVisual(false);
    }
    void onMenuItem(int w){
            if(w==0) new AlertDialog.Builder(this).setTitle("↺ Reiniciar juego")
                .setMessage("¿Reiniciar? Se pierde el progreso no guardado. Memory card y estados se conservan.")
                .setPositiveButton("Reiniciar",(a,b)->{ nativeQueue.add(()->Native.reset()); menuOpen=false; syncPause(); toast("Juego reiniciado"); })
                .setNegativeButton("Cancelar",(a,b)->{menuOpen=false; syncPause();})
                .setOnCancelListener(a->{menuOpen=false; syncPause();}).show();
            else if(w==1){ synchronized(rewindBuf){ byte[] st=null;
                    for(int i=0;i<(perfLight?1:4)&&!rewindBuf.isEmpty();i++) st=rewindBuf.removeLast();
                    if(st==null)toast("Sin punto de rebobinado todavía");
                    else { pendingState=st; toast("⏪ Rebobinado"); } } menuOpen=false; syncPause(); }
            else if(w==2) stateMenu(true);
            else if(w==3) stateMenu(false);
            else if(w==4){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*"); startActivityForResult(i,REQ_DISC); }
            else if(w==5){ speed=speed>=3?1:speed+1; menuOpen=false; syncPause(); toast("Velocidad "+speed+"x"); }
            else if(w==6) cheatsMenu();
            else if(w==7){ int f=(intPref("filter",0)+1)%4;
                prefs.edit().putInt("pg_filter_"+game.getName(),f).apply();
                filterView.invalidate(); menuOpen=false; syncPause(); toast("Filtro: "+new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"}[f]); }
            else if(w==8){ int a=(prefs.getInt("aspect",0)+1)%3; prefs.edit().putInt("aspect",a).apply();
                applyAspect(); menuOpen=false; syncPause(); toast("Aspecto: "+new String[]{"Original","Pantalla completa","Centrado"}[a]); }
            else if(w==9){ int st=(ctrlStyle()+1)%MainActivity.CTRL_STYLES.length;
                prefs.edit().putInt("ctrlstyle",st).apply(); buildUi(); showMenu();
                toast("🎮 Controles: "+MainActivity.CTRL_STYLES[st]); }
            else if(w==10){ editControlsDialog(); }
            else if(w==11){ capture(false); menuOpen=false; syncPause(); }
            else if(w==12){ capture(true); menuOpen=false; syncPause(); }
            else if(w==13){ gifFrames=Collections.synchronizedList(new ArrayList<>()); menuOpen=false; syncPause(); toast("🎞 Grabando GIF 5 s…"); }
            else if(w==14){ startMp4(); menuOpen=false; syncPause(); }
            else if(w==15){ if(server==null){createRoomDialog();} else roomMenu(); }
            else if(w==16){ chatDialog(); }
            else if(w==17){ menuOpen=false; syncPause(); }
            else finish();
    }
    File stateFile(int slot){ return new File(statesDir,game.getName()+".state"+slot); }
    void stateMenu(boolean save){ String[] items=new String[10];
        for(int i=0;i<10;i++){ File f=stateFile(i);
            items[i]="Estado "+(i+1)+(f.exists()?" · "+new java.text.SimpleDateFormat("dd/MM HH:mm").format(new Date(f.lastModified())):" · vacío"); }
        new AlertDialog.Builder(this).setTitle(save?"💾 Guardar estado":"📂 Cargar estado").setItems(items,(d,w)->{
            if(save){ final int slot=w; nativeQueue.add(()->{ byte[] data=Native.serialize();
                if(data==null){ runOnUiThread(()->toast("Este juego no permite estado ahora")); return; }
                File tmpF=new File(statesDir,stateFile(slot).getName()+".part");
                try{ try(FileOutputStream o=new FileOutputStream(tmpF)){ o.write(data); o.flush(); }
                    if(!tmpF.renameTo(stateFile(slot)))throw new Exception("rename");
                    runOnUiThread(()->toast("Estado "+(slot+1)+" guardado"));
                }catch(Exception e){ tmpF.delete();
                    runOnUiThread(()->toast("Error al guardar")); } }); }
            else { File f=stateFile(w); if(!f.exists()) toast("Estado vacío");
                else try{ if(f.length()<=0||f.length()>64L*1024*1024)throw new Exception("tamaño");
                    byte[] data=new byte[(int)f.length()];
                    try(FileInputStream in=new FileInputStream(f)){ int off=0,n;
                        while(off<data.length&&(n=in.read(data,off,data.length-off))>=0){ if(n==0)break; off+=n; }
                        if(off<data.length)throw new Exception("lectura corta"); }
                    pendingState=data; toast("Estado "+(w+1)+" cargando…"); }
                     catch(Exception e){ toast("Error al cargar"); } }
            menuOpen=false; syncPause(); }).setOnCancelListener(d->{menuOpen=false; syncPause();}).show(); }
    void capture(boolean share){ if(bitmap==null){toast("Aún sin imagen");return;} final Bitmap copy;
        synchronized(this){ copy=bitmap.copy(Bitmap.Config.ARGB_8888,false); }
        new Thread(()->{ try{ File out=mediaFile(".png");
            try(FileOutputStream o=new FileOutputStream(out)){ copy.compress(Bitmap.CompressFormat.PNG,100,o); }
            Uri uri=publishMedia(out,"image/png");
            prefs.edit().putInt("captures",prefs.getInt("captures",0)+1).apply();
            runOnUiThread(()->{ toast("Captura guardada en Pictures/OrangePS1");
                if(share&&uri!=null){ Intent i=new Intent(Intent.ACTION_SEND);
                    i.setType("image/png"); i.putExtra(Intent.EXTRA_STREAM,uri);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try{ startActivity(Intent.createChooser(i,"Compartir captura")); }
                    catch(Exception e){ toast("Sin app para compartir"); } }
                else if(share) toast("Compartir necesita Android 10+; captura sí se guardó"); });
        }catch(Exception e){ runOnUiThread(()->toast("No se pudo guardar captura")); } }).start(); }
    Uri publishMedia(File f,String mime)throws Exception{
        if(Build.VERSION.SDK_INT>=29){ ContentValues v=new ContentValues();
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,f.getName());
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE,mime);
            v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,(mime.startsWith("video")?Environment.DIRECTORY_MOVIES:Environment.DIRECTORY_PICTURES)+"/OrangePS1");
            v.put(android.provider.MediaStore.MediaColumns.IS_PENDING,1);
            Uri uri=getContentResolver().insert(
                mime.startsWith("video")?android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                        :android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
            if(uri==null)throw new Exception("MediaStore");
            try(OutputStream o=getContentResolver().openOutputStream(uri); FileInputStream in=new FileInputStream(f)){
                if(o==null)throw new Exception("MediaStore sin flujo");
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
            catch(Exception ex){ getContentResolver().delete(uri,null,null); throw ex; }
            ContentValues done=new ContentValues(); done.put(android.provider.MediaStore.MediaColumns.IS_PENDING,0);
            getContentResolver().update(uri,done,null,null);
            f.delete(); return uri;
        } else { File dir=new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES),"OrangePS1"); dir.mkdirs();
            File dst=new File(dir,f.getName());
            try(FileInputStream in=new FileInputStream(f); FileOutputStream o=new FileOutputStream(dst)){
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE,Uri.fromFile(dst))); return null; } }


    void cheatsMenu(){ List<Cheats.Cheat> list=Cheats.load(cheatsDir,game.getName());
        if(list.isEmpty()){ toast("Sin trucos. Agrégalos en la biblioteca: mantén presionado el juego → Trucos."); menuOpen=false; syncPause(); return; }
        String[] items=new String[list.size()];
        for(int i=0;i<list.size();i++) items[i]=(list.get(i).on?"✅ ":"⬜ ")+(list.get(i).fav?"⭐ ":"")+list.get(i).name;
        new AlertDialog.Builder(this).setTitle("🎩 Trucos GameShark").setItems(items,(d,w)->{
            list.get(w).on=!list.get(w).on; Cheats.save(cheatsDir,game.getName(),list);
            nativeQueue.add(()->Cheats.apply(cheatsDir,game.getName())); toast("🎩 Trucos actualizados"); menuOpen=false; syncPause();
        }).setOnCancelListener(d->{menuOpen=false; syncPause();}).show(); }
    File mediaFile(String ext){ File dir=new File(getCacheDir(),"media"); dir.mkdirs();
        return new File(dir,"ps1_"+System.currentTimeMillis()+ext); }
    void finishGif(){ final List<Bitmap> frames=gifFrames; gifFrames=null;
        new Thread(()->{ try{ File out=mediaFile(".gif");
                try(FileOutputStream o=new FileOutputStream(out)){ GifEncoder.write(frames,10,o); }
                publishMedia(out,"image/gif");
                prefs.edit().putInt("captures",prefs.getInt("captures",0)+1).apply();
                runOnUiThread(()->toast("🎞 GIF guardado en Pictures/OrangePS1"));
            }catch(Exception e){ runOnUiThread(()->toast("No se pudo guardar GIF")); } }).start(); }
    void startMp4(){ if(mp4!=null){ toast("Ya grabando MP4"); return; }
        mp4=new Mp4Recorder(mediaFile(".mp4")); mp4Left=Mp4Recorder.FPS*10; mp4.start();
        toast("🎬 Grabando MP4 10 s…"); }
    void finishMp4(){ final Mp4Recorder rec=mp4; mp4=null;
        new Thread(()->{ String err=rec.finish();
            if(err==null){ try{ publishMedia(rec.out,"video/mp4"); }catch(Exception e){ err=e.getMessage(); } }
            if(err==null)prefs.edit().putInt("captures",prefs.getInt("captures",0)+1).apply();
            final String errF=err; runOnUiThread(()->toast(errF==null?"🎬 MP4 guardado en Pictures/OrangePS1":"MP4 no disponible: "+errF)); }).start(); }
    String localIp(){ try{ Enumeration<NetworkInterface> ifs=NetworkInterface.getNetworkInterfaces();
            while(ifs.hasMoreElements()){ Enumeration<InetAddress> addrs=ifs.nextElement().getInetAddresses();
                while(addrs.hasMoreElements()){ InetAddress a=addrs.nextElement();
                    if(!a.isLoopbackAddress()&&a instanceof Inet4Address)return a.getHostAddress(); } }
        }catch(Exception e){} return "?"; }
    void createRoomDialog(){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(40,20,40,0);
        EditText rn=new EditText(this); rn.setHint("Nombre de la sala");
        rn.setText(prefs.getString("room_title","Sala Orange")); box.addView(rn);
        EditText mn=new EditText(this); mn.setHint("Tu nombre");
        mn.setText(prefs.getString("room_name","Anfitrión")); box.addView(mn);
        EditText pw=new EditText(this); pw.setHint("Contraseña (opcional)"); pw.setInputType(0x81); box.addView(pw);
        new AlertDialog.Builder(this).setTitle("👥 Crear sala WiFi").setView(box)
            .setMessage("Jugadores 2-4 + espectadores (hasta 8 invitados), misma WiFi. Comparte tu IP y la contraseña si pones una.")
            .setPositiveButton("Crear sala",(d,w)->{ roomName=rn.getText().toString().trim();
                if(roomName.isEmpty())roomName="Sala Orange";
                myName=mn.getText().toString().trim(); if(myName.isEmpty())myName="Anfitrión";
                roomPass=pw.getText().toString();
                if(roomPass.length()>64||roomPass.indexOf('\t')>=0||roomPass.indexOf('\r')>=0||roomPass.indexOf('\n')>=0){
                    toast("La contraseña debe tener hasta 64 caracteres y no incluir tabuladores ni saltos de línea");
                    menuOpen=false; syncPause();
                    return; }
                prefs.edit().putString("room_title",roomName).putString("room_name",myName).apply();
                startRoom(); menuOpen=false; syncPause(); })
            .setNegativeButton("Cancelar",(d,w)->{menuOpen=false; syncPause();})
            .setOnCancelListener(d->{menuOpen=false; syncPause();}).show(); }
    void chatDialog(){ if(server==null&&!guest){ toast("Crea o únete a una sala primero"); menuOpen=false; syncPause(); return; }
        EditText e=new EditText(this); e.setHint("Mensaje para la sala");
        new AlertDialog.Builder(this).setTitle("💬 Chat de la sala").setView(e)
            .setPositiveButton("Enviar",(d,w)->{ String msg=e.getText().toString().trim()
                    .replace('\n',' ').replace('\t',' ');
                if(msg.isEmpty()){menuOpen=false; syncPause();return;}
                if(msg.length()>200)msg=msg.substring(0,200);
                if(guest) sendGuest("CHAT\t"+msg);
                else { broadcastChat(myName+": "+msg,null); toast("💬 Tú: "+msg); }
                menuOpen=false; syncPause(); })
            .setNegativeButton("Cancelar",(d,w)->{menuOpen=false; syncPause();})
            .setOnCancelListener(d->{menuOpen=false; syncPause();}).show(); }
    void sendFramed(Socket g,int type,byte[] data){ try{ synchronized(g){ OutputStream o=g.getOutputStream();
            o.write(type); o.write((data.length>>24)&255); o.write((data.length>>16)&255);
            o.write((data.length>>8)&255); o.write(data.length&255); o.write(data); o.flush(); } }
        catch(Exception e){ guests.remove(g); } }
    void broadcastChat(String msg,Socket except){ byte[] data;
        try{ data=msg.getBytes("UTF-8"); }catch(Exception e){ return; }
        for(Socket g:new ArrayList<>(guests)) if(g!=except) sendFramed(g,'C',data); }
    void roomMenu(){ StringBuilder sb=new StringBuilder();
        sb.append("Sala: ").append(roomName).append("\nIP para invitados: ").append(localIp());
        sb.append(roomPass.isEmpty()?"\nSin contraseña":"\nCon contraseña (la que pusiste)");
        sb.append("\nEn sala: ").append(guests.size()).append(" (jugadores 2-4 + espectadores)");
        for(Socket g:guests){ Integer p=guestPort.get(g);
            sb.append("\n• ").append(guestName.getOrDefault(g,"?"))
              .append(p!=null&&p>0?" · jugador "+(p+1):" · espectador"); }
        new AlertDialog.Builder(this).setTitle("👥 Sala WiFi activa").setMessage(sb.toString())
            .setPositiveButton("Seguir jugando",(d,w)->{menuOpen=false; syncPause();})
            .setNeutralButton("💬 Chat",(d,w)->chatDialog())
            .setNegativeButton("Cerrar sala",(d,w)->{ closeRoom(); menuOpen=false; syncPause(); })
            .setOnCancelListener(d->{menuOpen=false; syncPause();}).show(); }
    void closeRoom(){ ServerSocket s=server; server=null; netRun=false;
        broadcastChat("La sala se cerró",null);
        try{ if(s!=null)s.close(); }catch(Exception e){}
        for(Socket g:new ArrayList<>(guests)) try{g.close();}catch(Exception e){}
        guests.clear(); guestPort.clear(); guestName.clear();
        synchronized(guestSlots){ for(int i=0;i<4;i++)guestSlots[i]=false; }
        for(int p=1;p<4;p++){ for(int i=0;i<16;i++)Native.setButtonPort(p,i,false);
            Native.setAnalog(p,0,0,0); Native.setAnalog(p,1,0,0); }
        toast("Sala cerrada"); }
    void startRoom(){ if(server!=null)return;
        try{ server=new ServerSocket(47831); }catch(Exception e){ toast("Sala error: "+e.getMessage()); return; }
        netRun=true;
        final ServerSocket srv=server;
        new Thread(()->{ try{
                runOnUiThread(()->new AlertDialog.Builder(this).setTitle("👥 Sala «"+roomName+"» creada")
                    .setMessage("En el otro teléfono: Orange PS1 → ☰ → Unirse a sala WiFi → IP:\n\n"+localIp()
                        +(roomPass.isEmpty()?"\n\nSin contraseña.":"\n\nCon la contraseña que pusiste.")
                        +"\n\nJugadores 2-4 + espectadores (hasta 8 invitados), misma WiFi. Tú eres jugador 1. Chat en el menú ☰.")
                    .setPositiveButton("Entendido",null).show());
                while(netRun&&server==srv){ Socket g=srv.accept(); g.setTcpNoDelay(true); g.setSoTimeout(WIFI_HELLO_TIMEOUT_MS);
                    if(roomConnections.incrementAndGet()>MAX_WIFI_CLIENTS){ roomConnections.decrementAndGet(); g.close(); continue; }
                    try{ new Thread(()->guestReader(g),"OrangePS1-room-client").start(); }
                    catch(RuntimeException e){ roomConnections.decrementAndGet(); g.close(); } }
            }catch(Exception e){ if(netRun)runOnUiThread(()->toast("Sala error: "+e.getMessage())); } }).start(); }
    String readBoundedLine(BufferedReader r,int maxChars)throws IOException{
        StringBuilder line=new StringBuilder(); int c;
        while((c=r.read())!=-1){
            if(c=='\n'){ int n=line.length(); if(n>0&&line.charAt(n-1)=='\r')line.setLength(n-1); return line.toString(); }
            if(line.length()>=maxChars)throw new IOException("mensaje WiFi demasiado largo");
            line.append((char)c);
        }
        return line.length()==0?null:line.toString(); }
    void guestReader(Socket g){ int port=0; String name="Jugador";
        try{ BufferedReader r=new BufferedReader(new InputStreamReader(g.getInputStream(),"UTF-8"));
            String hello=readBoundedLine(r,MAX_WIFI_LINE_CHARS); if(hello==null)throw new Exception("sin saludo");
            String[] hp=hello.split("\t",4);
            if(hp.length!=4||!hp[0].equals("HELLO")||hp[2].length()>64
                    ||(!hp[3].equals("spec")&&!hp[3].equals("play")))throw new Exception("protocolo");
            name=hp[1].trim(); if(name.isEmpty())name="Jugador"; if(name.length()>24)name=name.substring(0,24);
            if(!roomPass.isEmpty()&&!roomPass.equals(hp[2])){
                sendFramed(g,'C',"Contraseña incorrecta".getBytes("UTF-8"));
                throw new IOException("contraseña incorrecta"); }
            g.setSoTimeout(0);
            boolean wantsPlay=!hp[3].equals("spec");
            if(wantsPlay){ synchronized(guestSlots){ for(int i=1;i<4;i++) if(!guestSlots[i]){port=i;break;}
                    if(port>0)guestSlots[port]=true; } }
            guestPort.put(g,port); guestName.put(g,name); guests.add(g);
            final int fp=port; final String fn=name;
            if(port>0) nativeQueue.add(()->Native.setControllerDevice(fp,Native.DEV_DUALSHOCK));
            runOnUiThread(()->toast("👥 "+fn+(fp>0?" · jugador "+(fp+1):" · espectador")+" entró a «"+roomName+"»"));
            broadcastChat(fn+(fp>0?" entró como jugador "+(fp+1):" entró como espectador")+" a «"+roomName+"»",null);
            if(wantsPlay&&port==0) sendFramed(g,'C',"Jugadores completos: entras como espectador".getBytes("UTF-8"));
            String line;
            while(netRun&&(line=readBoundedLine(r,MAX_WIFI_LINE_CHARS))!=null){
                if(line.startsWith("CHAT\t")){ String msg=line.substring(5).trim();
                    if(!msg.isEmpty()){ if(msg.length()>200)msg=msg.substring(0,200);
                        broadcastChat(name+": "+msg,null);
                        final String fm=msg, fnn=name;
                        runOnUiThread(()->toast("💬 "+fnn+": "+fm)); } continue; }
                if(port==0)continue; // espectador no manda controles
                String[] p=line.split(" ");
                if(p.length==3&&p[0].equals("B")){ int id=Integer.parseInt(p[1]), state=Integer.parseInt(p[2]);
                    if(id<0||id>=16||(state!=0&&state!=1))throw new IOException("control B inválido");
                    Native.setButtonPort(port,id,state==1);
                }else if(p.length==4&&p[0].equals("A")){ int stick=Integer.parseInt(p[1]), x=Integer.parseInt(p[2]), y=Integer.parseInt(p[3]);
                    if(stick<0||stick>1||x< -32768||x>32767||y< -32768||y>32767)throw new IOException("control A inválido");
                    Native.setAnalog(port,stick,x,y);
                }else throw new IOException("mensaje WiFi inválido"); }
        }catch(Exception e){}
        boolean wasIn=guests.remove(g); guestPort.remove(g); guestName.remove(g);
        if(port>0){ synchronized(guestSlots){ guestSlots[port]=false; }
            for(int i=0;i<16;i++)Native.setButtonPort(port,i,false);
            Native.setAnalog(port,0,0,0); Native.setAnalog(port,1,0,0); }
        try{g.close();}catch(Exception e){}
        if(netRun&&wasIn){ broadcastChat(name+" salió de la sala",null);
            final String fn=name; runOnUiThread(()->toast("👥 "+fn+" salió")); }
        roomConnections.decrementAndGet(); }
    void sendFrameToGuests(Bitmap bmp){ try{ Bitmap small=Bitmap.createScaledBitmap(bmp,480,360,true);
            ByteArrayOutputStream bos=new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG,55,bos); byte[] data=bos.toByteArray();
            for(Socket g:new ArrayList<>(guests)) sendFramed(g,'F',data);
        }catch(Exception e){} }
    void sendGuest(String line){ if(guestOut==null)return;
        if(guestSender==null)guestSender=java.util.concurrent.Executors.newSingleThreadExecutor();
        guestSender.execute(()->{ if(guestOut!=null){ guestOut.println(line); guestOut.flush(); } }); }
    void startGuest(){ netRun=true; startMs=System.currentTimeMillis();
        hud.setText("👥 Conectando a "+guestIp+"…");
        new Thread(()->{ try{ guestSocket=new Socket(); guestSocket.connect(new InetSocketAddress(guestIp,47831),8000);
                guestOut=new PrintWriter(new OutputStreamWriter(guestSocket.getOutputStream(),"UTF-8"));
                guestOut.println("HELLO\t"+myName.replace('\t',' ')+"\t"+guestPass+"\t"+(spectator?"spec":"play"));
                guestOut.flush();
                runOnUiThread(()->hud.setText(spectator?"👥 Espectador en "+guestIp+" · chat en ☰"
                    :"👥 En sala de "+guestIp+" · tus botones son jugador 2-4 · chat en ☰"));
                InputStream in=guestSocket.getInputStream();
                while(netRun){ int type=in.read(); if(type<0)throw new Exception("sala cerrada");
                    int len=0; for(int i=0;i<4;i++){ int b=in.read(); if(b<0)throw new Exception("sala cerrada"); len=(len<<8)|b; }
                    if(len<=0||len>2000000)throw new Exception("frame inválido");
                    byte[] data=new byte[len]; int off=0;
                    while(off<len){ int n=in.read(data,off,len-off); if(n<0)throw new Exception("sala cerrada"); off+=n; }
                    if(type=='C'){ final String msg=new String(data,"UTF-8");
                        runOnUiThread(()->toast("💬 "+msg)); }
                    else { final Bitmap bmp=BitmapFactory.decodeByteArray(data,0,len);
                        if(bmp!=null) runOnUiThread(()->screen.setImageBitmap(bmp)); } }
            }catch(Exception e){ runOnUiThread(()->{ toast("No se pudo unir: "+e.getMessage()); finish(); }); } }).start(); }

    protected void onActivityResult(int req,int res,Intent data){ super.onActivityResult(req,res,data);
        if(req==REQ_DISC){ menuOpen=false; syncPause();
            if(res==RESULT_OK&&data!=null&&data.getData()!=null){
                String dn=""; try(android.database.Cursor c=getContentResolver().query(data.getData(),null,null,null,null)){
                    if(c!=null&&c.moveToFirst()){ int i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if(i>=0)dn=c.getString(i); } }catch(Exception e){}
                String dl=dn.toLowerCase(Locale.ROOT);
                if(MainActivity.noCopyOk(dn)){ // disco nuevo en sitio, sin copiar
                    try{ getContentResolver().takePersistableUriPermission(data.getData(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                    Intent i=new Intent(this,EmulatorActivity.class);
                    i.putExtra("game",dn); i.putExtra("gameUri",data.getData().toString());
                    startActivity(i); finish(); return; }
                if(dl.endsWith(".zip")){ // disco ZIP sin duplicar: referencia + cache temporal
                    try{ getContentResolver().takePersistableUriPermission(data.getData(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION); }catch(Exception e){}
                    final Uri zu=data.getData();
                    new Thread(()->{ String entry=null,base=null;
                        try(InputStream in=getContentResolver().openInputStream(zu);
                            java.util.zip.ZipInputStream z=new java.util.zip.ZipInputStream(in)){
                            java.util.zip.ZipEntry e;
                            while((e=z.getNextEntry())!=null){ if(e.isDirectory())continue;
                                String b=new File(e.getName()).getName(); String l=b.toLowerCase(Locale.ROOT);
                                boolean prio=l.endsWith(".cue")||l.endsWith(".m3u")||l.endsWith(".chd")||l.endsWith(".pbp")||l.endsWith(".iso");
                                boolean good=prio||l.endsWith(".bin")||l.endsWith(".img");
                                if(good&&(entry==null||prio)){ entry=e.getName(); base=b; if(prio)break; }
                                z.closeEntry(); } }catch(Exception e){}
                        final String fe=entry,fb=base;
                        runOnUiThread(()->{ if(fe==null){ toast("Ese ZIP no trae un disco PS1"); return; }
                            Intent i=new Intent(this,EmulatorActivity.class);
                            i.putExtra("game",fb); i.putExtra("gameUri",zu.toString()+"|ZIP|"+fe);
                            startActivity(i); finish(); }); }).start();
                    return; }
                // Cambiar disco: copia el disco elegido y reinicia con él conservando memory card
                new Thread(()->{ try{ String name="disco.iso";
                    try(android.database.Cursor c=getContentResolver().query(data.getData(),null,null,null,null)){
                        if(c!=null&&c.moveToFirst()){ int i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                            if(i>=0)name=c.getString(i); } }
                    File base=getExternalFilesDir(null); File dst=new File(new File(base,"games"),name);
                    try(InputStream in=getContentResolver().openInputStream(data.getData());
                        OutputStream out=new FileOutputStream(dst)){ byte[] buf=new byte[1<<16]; int n;
                        while((n=in.read(buf))>0)out.write(buf,0,n); }
                    runOnUiThread(()->{ Intent i=new Intent(this,EmulatorActivity.class);
                        i.putExtra("game",dst.getAbsolutePath()); startActivity(i); finish(); });
                    }catch(Exception e){ runOnUiThread(()->toast("No se pudo cambiar disco")); } }).start(); } } }

    public boolean onKeyDown(int code,KeyEvent e){
        int id=mapKey(code); if(id>=0){ if(guest&&!spectator)sendGuest("B "+id+" 1");
            else if(!guest)Native.setButton(id,true); return true; }
        if(code==KeyEvent.KEYCODE_BACK){ if(drawerOpen)closeDrawer(); else showMenu(); return true; } return super.onKeyDown(code,e); }
    public boolean onKeyUp(int code,KeyEvent e){ int id=mapKey(code);
        if(id>=0){ if(guest&&!spectator)sendGuest("B "+id+" 0");
            else if(!guest)Native.setButton(id,false); return true; } return super.onKeyUp(code,e); }
    int mapKey(int c){ for(int id=0;id<16;id++) if(prefs.getInt("map_"+id,-1)==c)return id;
        switch(c){
        case KeyEvent.KEYCODE_DPAD_UP:return Native.UP; case KeyEvent.KEYCODE_DPAD_DOWN:return Native.DOWN;
        case KeyEvent.KEYCODE_DPAD_LEFT:return Native.LEFT; case KeyEvent.KEYCODE_DPAD_RIGHT:return Native.RIGHT;
        case KeyEvent.KEYCODE_BUTTON_A:return Native.CRUZ; case KeyEvent.KEYCODE_BUTTON_B:return Native.CIRCULO;
        case KeyEvent.KEYCODE_BUTTON_X:return Native.CUADRADO; case KeyEvent.KEYCODE_BUTTON_Y:return Native.TRIANGULO;
        case KeyEvent.KEYCODE_BUTTON_L1:return Native.L1; case KeyEvent.KEYCODE_BUTTON_R1:return Native.R1;
        case KeyEvent.KEYCODE_BUTTON_L2:return Native.L2; case KeyEvent.KEYCODE_BUTTON_R2:return Native.R2;
        case KeyEvent.KEYCODE_BUTTON_START:return Native.START; case KeyEvent.KEYCODE_BUTTON_SELECT:return Native.SELECT;
        case KeyEvent.KEYCODE_BUTTON_THUMBL:return Native.L3; case KeyEvent.KEYCODE_BUTTON_THUMBR:return Native.R3;
        default:return -1; } }
    public boolean onGenericMotionEvent(MotionEvent e){
        if((e.getSource()&InputDevice.SOURCE_JOYSTICK)!=0){
            Native.setAnalog(0,0,dz(e.getAxisValue(MotionEvent.AXIS_X)),dz(e.getAxisValue(MotionEvent.AXIS_Y)));
            Native.setAnalog(0,1,dz(e.getAxisValue(MotionEvent.AXIS_Z)),dz(e.getAxisValue(MotionEvent.AXIS_RZ)));
            return true; } return super.onGenericMotionEvent(e); }

    int dz(float v){ float a=Math.abs(v); if(a<0.15f)return 0;
        float s=(a-0.15f)/0.85f; return (int)((v<0?-s:s)*32767); }
    // Pausa única: menú o segundo plano pausan juego Y audio; al cerrar el
    // menú tras volver de inicio el audio vuelve a sonar (antes quedaba mudo).
    void syncPause(){ boolean p=menuOpen||lifecyclePaused; paused=p; if(!p)nextDeadlineNs=0;
        if(audio!=null)try{ if(p){audio.pause();audio.flush();} else if(running)audio.play(); }catch(Exception e){} }
    protected void onPause(){ super.onPause(); if(!guest){lifecyclePaused=true; clearButtons(); syncPause();} }
    protected void onResume(){ super.onResume(); lifecyclePaused=false; syncPause(); }
    protected void onDestroy(){ running=false; netRun=false;
        try{ if(server!=null)server.close(); }catch(Exception e){}
        for(Socket g:guests) try{g.close();}catch(Exception e){}
        try{ if(guestSocket!=null)guestSocket.close(); }catch(Exception e){}
        if(guestSender!=null)guestSender.shutdownNow();
        if(frameSender!=null)frameSender.shutdownNow();
        if(!guest){ if(emuStarted&&startMs>0){ long played=System.currentTimeMillis()-startMs;
                if(played>0&&played<24L*3600*1000)
                    prefs.edit().putLong("play_"+game.getName(),prefs.getLong("play_"+game.getName(),0)+played).apply(); }
            if(audio!=null){ try{audio.pause();audio.flush();audio.stop();}catch(Exception e){} }
            try{ if(emuThread!=null)emuThread.join(3000); }catch(Exception e){}
            if(audio!=null)audio.release();
            if(emuThread==null||!emuThread.isAlive())Native.unload();
            if(gameFd!=null)try{gameFd.close();}catch(Exception e){}
            for(android.os.ParcelFileDescriptor pf:trackFds)try{pf.close();}catch(Exception e){}
            if(tempCue!=null)tempCue.delete();
            deleteTree(zipTempDir); }
        super.onDestroy(); }
}
