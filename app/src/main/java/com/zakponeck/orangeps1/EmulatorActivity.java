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
    final java.util.concurrent.ConcurrentLinkedQueue<Runnable> nativeQueue=new java.util.concurrent.ConcurrentLinkedQueue<>();
    final boolean[] guestSlots=new boolean[4];
    java.util.concurrent.ExecutorService guestSender, frameSender;
    Thread emuThread; AudioTrack audio;
    Bitmap bitmap; Bitmap[] bitmaps=new Bitmap[2]; int bmpIdx=0; ByteBuffer frameBuf;
    long frameTargetNs=16666667L; int ctrlDp=62, stickDp=92;
    ImageView screen; TextView hud;
    SharedPreferences prefs; Vibrator vib;
    int speed=1; long startMs; int frames=0; long fpsMs;
    long audioWrittenFrames=0; int audioCapFrames=4096; boolean perfLight=false;
    static final int REQ_DISC=20;
    File cheatsDir; boolean guest=false; String guestIp=null;
    final ArrayDeque<byte[]> rewindBuf=new ArrayDeque<>();
    volatile byte[] pendingState=null; long frameCount=0;
    volatile List<Bitmap> gifFrames=null; volatile Mp4Recorder mp4=null; volatile int mp4Left=0;
    ServerSocket server; final List<Socket> guests=new CopyOnWriteArrayList<>();
    final Map<Socket,Integer> guestPort=new ConcurrentHashMap<>();
    final Map<Socket,String> guestName=new ConcurrentHashMap<>();
    String roomName="Sala Orange", roomPass="", myName="Jugador", guestPass=""; boolean spectator=false;
    Socket guestSocket; PrintWriter guestOut; volatile boolean netRun=false;
    View filterView;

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
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        buildUi(); if(guest) startGuest(); else startEmu();
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    int ctrl(){ return ctrlDp; }
    void computeCtrl(){ int s=intPref("ctrlsize",0); int want=s==1?72:(s==2?52:62);
        int wDp=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int hDp=(int)(getResources().getDisplayMetrics().heightPixels/getResources().getDisplayMetrics().density);
        // En vertical estrecho, cruceta+botones (6 botones) deben caber sin encimarse
        int fit=(wDp-28)/6;
        ctrlDp=Math.max(42,Math.min(want,fit));
        stickDp=wDp<hDp?Math.max(64,Math.min(92,wDp/4)):92; }
    boolean boolPref(String k,boolean def){ int v=prefs.getInt("pg_"+k+"_"+game.getName(),-1);
        return v<0?prefs.getBoolean(k,def):v==1; }
    int intPref(String k,int def){ int v=prefs.getInt("pg_"+k+"_"+game.getName(),-1);
        return v<0?prefs.getInt(k,def):v; }

    void applyAspect(){ if(screen==null)return; int a=prefs.getInt("aspect",0);
        screen.setScaleType(a==1?ImageView.ScaleType.FIT_XY:a==2?ImageView.ScaleType.CENTER:ImageView.ScaleType.FIT_CENTER); }
    void buildUi(){ computeCtrl();
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        screen=new ImageView(this); applyAspect();
        root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        filterView=new View(this){ Paint scanPaint, vigPaint; int builtMode=-1,builtW=0,builtH=0;
            protected void onDraw(Canvas cv){ super.onDraw(cv);
            int mode=guest?prefs.getInt("filter",0):(perfLight()?0:intPref("filter",0)); if(mode==0)return;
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
        Button menu=roundBtn("☰",0xCCFF7A00); menu.setOnClickListener(v->showMenu());
        FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.TOP|Gravity.RIGHT); mp.setMargins(0,dp(10),dp(12),0);
        root.addView(menu,mp);
        // L/R arriba
        LinearLayout topL=new LinearLayout(this); topL.addView(holdBtn("L2",Native.L2)); topL.addView(holdBtn("L1",Native.L1));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT); lp.setMargins(dp(10),dp(10),0,0); root.addView(topL,lp);
        LinearLayout topR=new LinearLayout(this); topR.addView(holdBtn("R1",Native.R1)); topR.addView(holdBtn("R2",Native.R2));
        FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT); rp.setMargins(0,dp(70),dp(70),0); root.addView(topR,rp);
        // D-pad izquierda abajo
        root.addView(dpad(),bottomParams(Gravity.LEFT,10,86));
        // △○✕□ derecha abajo
        root.addView(faceButtons(),bottomParams(Gravity.RIGHT,10,86));
        // SELECT START centro abajo
        LinearLayout ss=new LinearLayout(this); ss.addView(holdBtn("SELECT",Native.SELECT)); ss.addView(holdBtn("START",Native.START));
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL); sp.bottomMargin=dp(14); root.addView(ss,sp);
        if(boolPref("sticks",true)){
            int side=ctrlDp*3+18;
            FrameLayout.LayoutParams s1=bottomParams(Gravity.LEFT,side,14); s1.width=dp(stickDp); s1.height=dp(stickDp);
            root.addView(stick(0,"L3"),s1);
            FrameLayout.LayoutParams s2=bottomParams(Gravity.RIGHT,side,14); s2.width=dp(stickDp); s2.height=dp(stickDp);
            root.addView(stick(1,"R3"),s2);
        }
        setContentView(root);
    }
    FrameLayout.LayoutParams bottomParams(int grav,int side,int bottom){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|grav);
        if(grav==Gravity.LEFT)p.leftMargin=dp(side); else p.rightMargin=dp(side); p.bottomMargin=dp(bottom); return p; }
    Button roundBtn(String s,int color){ Button b=new Button(this); b.setText(s); b.setTextColor(Color.WHITE);
        b.setTextSize(17); b.setTypeface(Typeface.DEFAULT_BOLD); b.setAllCaps(false);
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(color); g.setStroke(2,0x88FFFFFF);
        b.setBackground(g); b.setPadding(0,0,0,0); return b; }
    Button holdBtn(String s,int id){ Button b=roundBtn(s,prefs.getBoolean("ctrl_opaque",false)?0xF0332255:0x99332255);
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
    void buzz(){ if(prefs.getBoolean("vibrate",true)&&vib!=null) vib.vibrate(18); }
    View dpad(){ LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER);
        LinearLayout r1=new LinearLayout(this); r1.setGravity(Gravity.CENTER); r1.addView(holdBtn("▲",Native.UP)); col.addView(r1);
        LinearLayout r2=new LinearLayout(this); r2.addView(holdBtn("◀",Native.LEFT));
        View mid=new View(this); mid.setLayoutParams(new LinearLayout.LayoutParams(dp(ctrl()),dp(ctrl()))); r2.addView(mid);
        r2.addView(holdBtn("▶",Native.RIGHT)); col.addView(r2);
        LinearLayout r3=new LinearLayout(this); r3.setGravity(Gravity.CENTER); r3.addView(holdBtn("▼",Native.DOWN)); col.addView(r3);
        return col; }
    View faceButtons(){ LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER);
        LinearLayout r1=new LinearLayout(this); r1.setGravity(Gravity.CENTER); r1.addView(holdBtn("△",Native.TRIANGULO)); col.addView(r1);
        LinearLayout r2=new LinearLayout(this); r2.addView(holdBtn("□",Native.CUADRADO));
        View mid=new View(this); mid.setLayoutParams(new LinearLayout.LayoutParams(dp(ctrl()),dp(ctrl()))); r2.addView(mid);
        r2.addView(holdBtn("○",Native.CIRCULO)); col.addView(r2);
        LinearLayout r3=new LinearLayout(this); r3.setGravity(Gravity.CENTER); r3.addView(holdBtn("✕",Native.CRUZ)); col.addView(r3);
        return col; }
    View stick(final int index,String label){ final TextView t=new TextView(this); t.setText(label); t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER); t.setTextSize(15); t.setTypeface(Typeface.DEFAULT_BOLD);
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(0x99443366); g.setStroke(2,0x88FFFFFF); t.setBackground(g);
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

    // Rendimiento ligero tipo ePSXe: 1x sin 2x/filtros, frameskip auto real,
    // GPU/SPU en hilo, audio ligero. Perfil por juego 2 manda; si no, el
    // ajuste global (activado por defecto). Calidad/Equilibrado lo apagan.
    boolean perfLight(){ int p=prefs.getInt("profile_"+game.getName(),0);
        return p==2 || (p==0 && prefs.getBoolean("perf_epsxe",true)); }
    void applyOptions(){
        perfLight=perfLight();
        Native.setCoreOption("pcsx_rearmed_bios","auto");
        Native.setCoreOption("pcsx_rearmed_drc","enabled");
        Native.setCoreOption("pcsx_rearmed_psxclock","auto");
        Native.setCoreOption("pcsx_rearmed_cd_readahead",perfLight?"32":"12");
        Native.setCoreOption("pcsx_rearmed_gpu_thread_rendering","auto");
        Native.setCoreOption("pcsx_rearmed_spu_thread",perfLight?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_spu_reverb",perfLight?"disabled":"enabled");
        Native.setCoreOption("pcsx_rearmed_spu_interpolation",perfLight?"simple":"gaussian");
        Native.setCoreOption("pcsx_rearmed_scale_hires",perfLight?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_neon_enhancement_enable",(!perfLight&&boolPref("enhance",false))?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_dithering",(!perfLight&&boolPref("dither",true))?"enabled":"disabled");
        boolean fs=perfLight||boolPref("frameskip",false);
        Native.setCoreOption("pcsx_rearmed_frameskip_type",fs?"auto_threshold":"disabled");
        Native.setCoreOption("pcsx_rearmed_frameskip_threshold","33");
        Native.setCoreOption("pcsx_rearmed_multitap",prefs.getBoolean("multitap",false)?"ports 1 and 2":"disabled");
        int region=prefs.getInt("region",0);
        Native.setCoreOption("pcsx_rearmed_region",region==1?"ntsc":(region==2?"pal":"auto"));
        Native.setCoreOption("pcsx_rearmed_memcard1","shared");
        Native.setCoreOption("pcsx_rearmed_memcard2","shared");
    }
    void startEmu(){
        String core=new File(getApplicationInfo().nativeLibraryDir,"libpcsx.so").getAbsolutePath();
        applyOptions();
        if(!Native.loadCore(core,systemDir.getAbsolutePath(),saveDir.getAbsolutePath())){
            toast("No se pudo cargar el núcleo PCSX"); finish(); return; }
        applyOptions();
        String loadPath=game.getAbsolutePath();
        if(gameUri!=null){ // sin copiar: se lee en sitio por el descriptor SAF
            try{ gameFd=getContentResolver().openFileDescriptor(Uri.parse(gameUri),"r");
                if(gameFd==null)throw new Exception("sin acceso");
                loadPath="/proc/self/fd/"+gameFd.getFd();
            }catch(Exception e){ toast("Sin acceso al archivo sin copiar. Vuelve a añadirlo desde 📂 Añadir sin copiar.");
                Native.unload(); finish(); return; } }
        if(!Native.loadGame(loadPath)){
            toast(gameUri!=null?"No se pudo abrir en sitio. Si es CUE/M3U/ZIP, impórtalo copiando (➕ Juego)."
                :"No se pudo abrir el juego. Revisa BIOS y formato (ISO/BIN+CUE/CHD/PBP).");
            Native.unload(); finish(); return; }
        int pad=intPref("pad",0);
        Native.setControllerDevice(0,pad==1?Native.DEV_STANDARD:(pad==2?Native.DEV_ANALOG:Native.DEV_DUALSHOCK));
        frameBuf=ByteBuffer.allocateDirect(1280*1024*2).order(ByteOrder.nativeOrder());
        int rate=Native.sampleRate(); if(rate<8000)rate=44100;
        int min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        audio=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,Math.max(min,16384),AudioTrack.MODE_STREAM);
        int fx=Native.fpsX100(); if(fx>1000&&fx<24000)frameTargetNs=100000000000L/fx;
        try{ audioCapFrames=Math.max(512,audio.getBufferSizeInFrames()); }catch(Exception ex){}
        audio.play(); running=true; emuStarted=true; startMs=System.currentTimeMillis(); fpsMs=startMs;
        emuThread=new Thread(this::loop); emuThread.start();
        nativeQueue.add(()->{ int n=Cheats.apply(cheatsDir,game.getName());
            if(n>0)runOnUiThread(()->toast("🎩 "+n+" truco(s) activo(s)")); });
        toast("▶ "+game.getName());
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
            if(prefs.getBoolean("rewind",true)&&frameCount%(perfLight?600:180)==0){ byte[] st=Native.serialize();
                if(st!=null){ synchronized(rewindBuf){ rewindBuf.addLast(st);
                    while(rewindBuf.size()>10)rewindBuf.removeFirst(); } } }
            int wh=Native.copyFrame(frameBuf); int w=wh&0xFFFF,h=(wh>>16)&0xFFFF;
            if(w>0&&h>0){ bmpIdx^=1;
                if(bitmaps[bmpIdx]==null||bitmaps[bmpIdx].getWidth()!=w||bitmaps[bmpIdx].getHeight()!=h)
                    bitmaps[bmpIdx]=Bitmap.createBitmap(w,h,Bitmap.Config.RGB_565);
                bitmap=bitmaps[bmpIdx];
                frameBuf.rewind(); bitmap.copyPixelsFromBuffer(frameBuf);
                final Bitmap bmp=bitmap; runOnUiThread(()->screen.setImageBitmap(bmp));
                if(gifFrames!=null&&frameCount%6==0){ gifFrames.add(Bitmap.createScaledBitmap(bmp,320,240,true));
                    if(gifFrames.size()>=50) finishGif(); }
                if(mp4!=null&&frameCount%3==0){ mp4.offer(Bitmap.createScaledBitmap(bmp,Mp4Recorder.W,Mp4Recorder.H,true));
                    if(--mp4Left<=0) finishMp4(); }
                if(!guests.isEmpty()&&frameCount%4==0){ final Bitmap snap=bmp.copy(Bitmap.Config.ARGB_8888,false);
                    if(frameSender==null)frameSender=java.util.concurrent.Executors.newSingleThreadExecutor();
                    if(((java.util.concurrent.ThreadPoolExecutor)frameSender).getQueue().isEmpty())
                        frameSender.execute(()->sendFrameToGuests(snap)); else snap.recycle(); } }
            int n; while((n=Native.drainAudio(abuf))>0) if(audio!=null){ int aw=speed>1?audio.write(abuf,0,n,AudioTrack.WRITE_NON_BLOCKING):audio.write(abuf,0,n); if(aw>0)audioWrittenFrames+=aw/2; }
            frames+=speed; long now=System.currentTimeMillis();
            if(now-fpsMs>=1000){ final int fps=frames; frames=0; fpsMs=now;
                runOnUiThread(()->hud.setText(fps+" FPS · "+game.getName())); }
            long elapsedNs=System.nanoTime()-t0; long targetNs=frameTargetNs;
            if(elapsedNs<targetNs) try{Thread.sleep((targetNs-elapsedNs)/1000000,(int)((targetNs-elapsedNs)%1000000));}catch(Exception e){}
        } }
    void clearButtons(){ for(int i=0;i<16;i++)Native.setButton(i,false);
        Native.setAnalog(0,0,0,0); Native.setAnalog(0,1,0,0); }
    void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }

    void showMenu(){ if(guest){ new AlertDialog.Builder(this).setTitle("👥 Sala WiFi"+(spectator?" · espectador":""))
            .setItems(new String[]{"▶ Seguir","💬 Chat de la sala","🚪 Salir de la sala"},
                (d,w)->{ if(w==1)chatDialog(); else if(w==2)finish(); }).show(); return; }
        menuOpen=true; clearButtons(); syncPause();
        String[] items={"↺ Reiniciar juego","⏪ Rebobinar ~10 s","💾 Guardar estado","📂 Cargar estado","💿 Cambiar disco (reinicia el juego)",
            "⏩ Velocidad: "+speed+"x","🎩 Trucos GameShark","📺 Filtro: "+new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"}[Math.min(intPref("filter",0),3)],
            "🖥 Aspecto: "+new String[]{"Original","Pantalla completa","Centrado"}[Math.min(prefs.getInt("aspect",0),2)],
            "📸 Captura","📤 Captura y compartir","🎞 Grabar GIF 5 s","🎬 Grabar MP4 10 s",
            server==null?"👥 Crear sala WiFi (2-4 + espectadores)":"👥 Sala activa: "+guests.size()+" en sala",
            "💬 Chat de la sala","▶ Seguir jugando","🚪 Salir"};
        new AlertDialog.Builder(this).setTitle(game.getName()).setItems(items,(d,w)->{
            if(w==0) new AlertDialog.Builder(this).setTitle("↺ Reiniciar juego")
                .setMessage("¿Reiniciar? Se pierde el progreso no guardado. Memory card y estados se conservan.")
                .setPositiveButton("Reiniciar",(a,b)->{ nativeQueue.add(()->Native.reset()); menuOpen=false; syncPause(); toast("Juego reiniciado"); })
                .setNegativeButton("Cancelar",(a,b)->{menuOpen=false; syncPause();}).show();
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
            else if(w==9){ capture(false); menuOpen=false; syncPause(); }
            else if(w==10){ capture(true); menuOpen=false; syncPause(); }
            else if(w==11){ gifFrames=Collections.synchronizedList(new ArrayList<>()); menuOpen=false; syncPause(); toast("🎞 Grabando GIF 5 s…"); }
            else if(w==12){ startMp4(); menuOpen=false; syncPause(); }
            else if(w==13){ if(server==null){createRoomDialog();} else roomMenu(); }
            else if(w==14){ chatDialog(); }
            else if(w==15){ menuOpen=false; syncPause(); }
            else finish();
        }).setOnCancelListener(d->{menuOpen=false; syncPause();}).show(); }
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
            v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/OrangePS1");
            Uri uri=getContentResolver().insert(
                mime.startsWith("video")?android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                        :android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
            if(uri==null)throw new Exception("MediaStore");
            try(OutputStream o=getContentResolver().openOutputStream(uri); FileInputStream in=new FileInputStream(f)){
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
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
            .setMessage("Jugadores 2-4 + espectadores, misma WiFi. Comparte tu IP y la contraseña si pones una.")
            .setPositiveButton("Crear sala",(d,w)->{ roomName=rn.getText().toString().trim();
                if(roomName.isEmpty())roomName="Sala Orange";
                myName=mn.getText().toString().trim(); if(myName.isEmpty())myName="Anfitrión";
                roomPass=pw.getText().toString();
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
                        +"\n\nJugadores 2-4 + espectadores, misma WiFi. Tú eres jugador 1. Chat en el menú ☰.")
                    .setPositiveButton("Entendido",null).show());
                while(netRun&&server==srv){ Socket g=srv.accept(); g.setTcpNoDelay(true);
                    new Thread(()->guestReader(g)).start(); }
            }catch(Exception e){ if(netRun)runOnUiThread(()->toast("Sala error: "+e.getMessage())); } }).start(); }
    void guestReader(Socket g){ int port=0; String name="Jugador";
        try{ BufferedReader r=new BufferedReader(new InputStreamReader(g.getInputStream(),"UTF-8"));
            String hello=r.readLine(); if(hello==null)throw new Exception("sin saludo");
            String[] hp=hello.split("\t",4);
            if(hp.length<4||!hp[0].equals("HELLO"))throw new Exception("protocolo");
            name=hp[1].trim(); if(name.isEmpty())name="Jugador"; if(name.length()>24)name=name.substring(0,24);
            if(!roomPass.isEmpty()&&!roomPass.equals(hp[2])){
                sendFramed(g,'C',"Contraseña incorrecta".getBytes("UTF-8"));
                try{Thread.sleep(300);}catch(Exception e){} g.close(); return; }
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
            while(netRun&&(line=r.readLine())!=null){
                if(line.startsWith("CHAT\t")){ String msg=line.substring(5).trim();
                    if(!msg.isEmpty()){ if(msg.length()>200)msg=msg.substring(0,200);
                        broadcastChat(name+": "+msg,null);
                        final String fm=msg, fnn=name;
                        runOnUiThread(()->toast("💬 "+fnn+": "+fm)); } continue; }
                if(port==0)continue; // espectador no manda controles
                String[] p=line.split(" ");
                if(p[0].equals("B")&&p.length==3) Native.setButtonPort(port,Integer.parseInt(p[1]),p[2].equals("1"));
                else if(p[0].equals("A")&&p.length==4) Native.setAnalog(port,Integer.parseInt(p[1]),
                    Integer.parseInt(p[2]),Integer.parseInt(p[3])); }
        }catch(Exception e){}
        boolean wasIn=guests.remove(g); guestPort.remove(g); guestName.remove(g);
        if(port>0){ synchronized(guestSlots){ guestSlots[port]=false; }
            for(int i=0;i<16;i++)Native.setButtonPort(port,i,false);
            Native.setAnalog(port,0,0,0); Native.setAnalog(port,1,0,0); }
        try{g.close();}catch(Exception e){}
        if(netRun&&wasIn){ broadcastChat(name+" salió de la sala",null);
            final String fn=name; runOnUiThread(()->toast("👥 "+fn+" salió")); } }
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
                if(dl.endsWith(".zip")){ toast("El núcleo no lee ZIP directo: descomprímelo importándolo en la biblioteca (➕ Juego) y elige ese disco."); return; }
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
        if(code==KeyEvent.KEYCODE_BACK){ showMenu(); return true; } return super.onKeyDown(code,e); }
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
    void syncPause(){ boolean p=menuOpen||lifecyclePaused; paused=p;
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
            if(gameFd!=null)try{gameFd.close();}catch(Exception e){} }
        super.onDestroy(); }
}
