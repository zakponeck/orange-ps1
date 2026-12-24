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
    volatile boolean running=false, paused=false, menuOpen=false, emuStarted=false;
    final java.util.concurrent.ConcurrentLinkedQueue<Runnable> nativeQueue=new java.util.concurrent.ConcurrentLinkedQueue<>();
    final boolean[] guestSlots=new boolean[4];
    java.util.concurrent.ExecutorService guestSender, frameSender;
    Thread emuThread; AudioTrack audio;
    Bitmap bitmap; Bitmap[] bitmaps=new Bitmap[2]; int bmpIdx=0; ByteBuffer frameBuf;
    long frameTargetNs=16666667L; int ctrlDp=62, stickDp=92;
    ImageView screen; TextView hud;
    SharedPreferences prefs; Vibrator vib;
    int speed=1; long startMs; int frames=0; long fpsMs;
    static final int REQ_DISC=20;
    File cheatsDir; boolean guest=false; String guestIp=null;
    final ArrayDeque<byte[]> rewindBuf=new ArrayDeque<>();
    volatile byte[] pendingState=null; long frameCount=0;
    volatile List<Bitmap> gifFrames=null; volatile Mp4Recorder mp4=null; volatile int mp4Left=0;
    ServerSocket server; final List<Socket> guests=new CopyOnWriteArrayList<>();
    Socket guestSocket; PrintWriter guestOut; volatile boolean netRun=false;
    View filterView;

    protected void onCreate(Bundle b){ super.onCreate(b);
        prefs=getSharedPreferences("orangeps1",MODE_PRIVATE);
        vib=(Vibrator)getSystemService(VIBRATOR_SERVICE);
        guestIp=getIntent().getStringExtra("guestIp"); guest=guestIp!=null;
        game=new File(guest?"sala-wifi":getIntent().getStringExtra("game"));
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

    void buildUi(){ computeCtrl();
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        screen=new ImageView(this); screen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        filterView=new View(this){ Paint scanPaint, vigPaint; int builtMode=-1,builtW=0,builtH=0;
            protected void onDraw(Canvas cv){ super.onDraw(cv);
            int mode=prefs.getInt("filter",0); if(mode==0)return;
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
            root.addView(stick(0,"L3"),bottomParams(Gravity.LEFT,side,14));
            root.addView(stick(1,"R3"),bottomParams(Gravity.RIGHT,side,14));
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
    Button holdBtn(String s,int id){ Button b=roundBtn(s,0x99332255);
        int w=s.length()>2?dp(74):dp(ctrl()); int h=s.length()>2?dp(40):dp(ctrl());
        b.setLayoutParams(new LinearLayout.LayoutParams(w,h));
        b.setOnTouchListener((v,e)->{ if(e.getAction()==MotionEvent.ACTION_DOWN){
                if(guest)sendGuest("B "+id+" 1"); else Native.setButton(id,true); buzz(); }
            else if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL
                    ||e.getActionMasked()==MotionEvent.ACTION_POINTER_UP
                    ||(e.getAction()==MotionEvent.ACTION_MOVE&&(e.getX()<0||e.getY()<0||e.getX()>v.getWidth()||e.getY()>v.getHeight()))){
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
        t.setOnTouchListener((v,e)->{ float cx=v.getWidth()/2f, cy=v.getHeight()/2f;
            float dx=(e.getX()-cx)/cx, dy=(e.getY()-cy)/cy;
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&Math.abs(dx)<0.3f&&Math.abs(dy)<0.3f){
                if(guest)sendGuest("B "+l3+" 1"); else Native.setButton(l3,true); buzz(); }
            if(Math.abs(dx)<0.12f)dx=0; if(Math.abs(dy)<0.12f)dy=0;
            if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL
                    ||e.getActionMasked()==MotionEvent.ACTION_POINTER_UP){
                if(guest){sendGuest("A "+index+" 0 0");sendGuest("B "+l3+" 0");}
                else {Native.setAnalog(0,index,0,0);Native.setButton(l3,false);} }
            else if(guest)sendGuest("A "+index+" "+(int)(clamp(dx)*32767)+" "+(int)(clamp(dy)*32767));
            else Native.setAnalog(0,index,(int)(clamp(dx)*32767),(int)(clamp(dy)*32767));
            return true; }); return t; }
    float clamp(float v){ return Math.max(-1,Math.min(1,v)); }

    void applyOptions(){
        Native.setCoreOption("pcsx_rearmed_bios","auto");
        Native.setCoreOption("pcsx_rearmed_neon_enhancement_enable",boolPref("enhance",false)?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_dithering",prefs.getBoolean("dither",true)?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_frameskip_type",boolPref("frameskip",false)?"auto":"disabled");
        Native.setCoreOption("pcsx_rearmed_multitap",prefs.getBoolean("multitap",false)?"enabled":"disabled");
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
        if(!Native.loadGame(game.getAbsolutePath())){
            toast("No se pudo abrir el juego. Revisa BIOS y formato (ISO/BIN+CUE/CHD/PBP)."); Native.unload(); finish(); return; }
        int pad=intPref("pad",0);
        Native.setControllerDevice(0,pad==1?Native.DEV_STANDARD:(pad==2?Native.DEV_ANALOG:Native.DEV_DUALSHOCK));
        frameBuf=ByteBuffer.allocateDirect(1280*1024*2).order(ByteOrder.nativeOrder());
        int rate=Native.sampleRate(); if(rate<8000)rate=44100;
        int min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        audio=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,Math.max(min,16384),AudioTrack.MODE_STREAM);
        int fx=Native.fpsX100(); if(fx>1000&&fx<24000)frameTargetNs=100000000000L/fx;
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
            for(int i=0;i<speed;i++) Native.runFrame();
            frameCount++;
            if(prefs.getBoolean("rewind",true)&&frameCount%180==0){ byte[] st=Native.serialize();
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
            int n; while((n=Native.drainAudio(abuf))>0) if(audio!=null){ if(speed>1) audio.write(abuf,0,n,AudioTrack.WRITE_NON_BLOCKING); else audio.write(abuf,0,n); }
            frames+=speed; long now=System.currentTimeMillis();
            if(now-fpsMs>=1000){ final int fps=frames; frames=0; fpsMs=now;
                runOnUiThread(()->hud.setText(fps+" FPS · "+game.getName())); }
            long elapsedNs=System.nanoTime()-t0; long targetNs=frameTargetNs;
            if(elapsedNs<targetNs) try{Thread.sleep((targetNs-elapsedNs)/1000000,(int)((targetNs-elapsedNs)%1000000));}catch(Exception e){}
        } }
    void clearButtons(){ for(int i=0;i<16;i++)Native.setButton(i,false);
        Native.setAnalog(0,0,0,0); Native.setAnalog(0,1,0,0); }
    void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }

    void showMenu(){ if(guest){ new AlertDialog.Builder(this).setTitle("👥 Sala WiFi")
            .setItems(new String[]{"▶ Seguir","🚪 Salir de la sala"},(d,w)->{ if(w==1)finish(); }).show(); return; }
        paused=true; menuOpen=true; clearButtons();
        String[] items={"↺ Reiniciar juego","⏪ Rebobinar ~10 s","💾 Guardar estado","📂 Cargar estado","💿 Cambiar disco (reinicia el juego)",
            "⏩ Velocidad: "+speed+"x","🎩 Trucos GameShark","📺 Filtro: "+new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"}[prefs.getInt("filter",0)],
            "📸 Captura","🎞 Grabar GIF 5 s","🎬 Grabar MP4 10 s",
            server==null?"👥 Crear sala WiFi (2-4)":"👥 Sala activa: "+guests.size()+" invitado(s)",
            "▶ Seguir jugando","🚪 Salir"};
        new AlertDialog.Builder(this).setTitle(game.getName()).setItems(items,(d,w)->{
            if(w==0) new AlertDialog.Builder(this).setTitle("↺ Reiniciar juego")
                .setMessage("¿Reiniciar? Se pierde el progreso no guardado. Memory card y estados se conservan.")
                .setPositiveButton("Reiniciar",(a,b)->{ nativeQueue.add(()->Native.reset()); paused=false; menuOpen=false; toast("Juego reiniciado"); })
                .setNegativeButton("Cancelar",(a,b)->{paused=false;menuOpen=false;}).show();
            else if(w==1){ synchronized(rewindBuf){ byte[] st=null;
                    for(int i=0;i<4&&!rewindBuf.isEmpty();i++) st=rewindBuf.removeLast();
                    if(st==null)toast("Sin punto de rebobinado todavía");
                    else { pendingState=st; toast("⏪ Rebobinado"); } } paused=false; menuOpen=false; }
            else if(w==2) stateMenu(true);
            else if(w==3) stateMenu(false);
            else if(w==4){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*"); startActivityForResult(i,REQ_DISC); }
            else if(w==5){ speed=speed>=3?1:speed+1; paused=false; menuOpen=false; toast("Velocidad "+speed+"x"); }
            else if(w==6) cheatsMenu();
            else if(w==7){ int f=(prefs.getInt("filter",0)+1)%4; prefs.edit().putInt("filter",f).apply();
                filterView.invalidate(); paused=false; menuOpen=false; toast("Filtro: "+new String[]{"Ninguno","CRT suave","CRT fuerte","Scanlines"}[f]); }
            else if(w==8){ capture(); paused=false; menuOpen=false; }
            else if(w==9){ gifFrames=Collections.synchronizedList(new ArrayList<>()); paused=false; menuOpen=false; toast("🎞 Grabando GIF 5 s…"); }
            else if(w==10){ startMp4(); paused=false; menuOpen=false; }
            else if(w==11){ if(server==null){startRoom(); paused=false; menuOpen=false;} else roomMenu(); }
            else if(w==12){ paused=false; menuOpen=false; }
            else finish();
        }).setOnCancelListener(d->{paused=false;menuOpen=false;}).show(); }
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
            paused=false; menuOpen=false; }).setOnCancelListener(d->{paused=false;menuOpen=false;}).show(); }
    void capture(){ if(bitmap==null)return; final Bitmap copy;
        synchronized(this){ copy=bitmap.copy(Bitmap.Config.ARGB_8888,false); }
        new Thread(()->{ try{ File out=mediaFile(".png");
            try(FileOutputStream o=new FileOutputStream(out)){ copy.compress(Bitmap.CompressFormat.PNG,100,o); }
            publishMedia(out,"image/png");
            prefs.edit().putInt("captures",prefs.getInt("captures",0)+1).apply();
            runOnUiThread(()->toast("Captura guardada en Pictures/OrangePS1"));
        }catch(Exception e){ runOnUiThread(()->toast("No se pudo guardar captura")); } }).start(); }
    void publishMedia(File f,String mime)throws Exception{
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
            f.delete();
        } else { File dir=new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES),"OrangePS1"); dir.mkdirs();
            File dst=new File(dir,f.getName());
            try(FileInputStream in=new FileInputStream(f); FileOutputStream o=new FileOutputStream(dst)){
                byte[] buf=new byte[8192]; int n; while((n=in.read(buf))>0)o.write(buf,0,n); }
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE,Uri.fromFile(dst))); } }


    void cheatsMenu(){ List<Cheats.Cheat> list=Cheats.load(cheatsDir,game.getName());
        if(list.isEmpty()){ toast("Sin trucos. Agrégalos en la biblioteca: mantén presionado el juego → Trucos."); paused=false; menuOpen=false; return; }
        String[] items=new String[list.size()];
        for(int i=0;i<list.size();i++) items[i]=(list.get(i).on?"✅ ":"⬜ ")+list.get(i).name;
        new AlertDialog.Builder(this).setTitle("🎩 Trucos GameShark").setItems(items,(d,w)->{
            list.get(w).on=!list.get(w).on; Cheats.save(cheatsDir,game.getName(),list);
            nativeQueue.add(()->Cheats.apply(cheatsDir,game.getName())); toast("🎩 Trucos actualizados"); paused=false; menuOpen=false;
        }).setOnCancelListener(d->{paused=false;menuOpen=false;}).show(); }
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
    void roomMenu(){ new AlertDialog.Builder(this).setTitle("👥 Sala WiFi activa")
            .setMessage("IP para invitados: "+localIp()+"\nInvitados: "+guests.size()+" de 3")
            .setPositiveButton("Seguir jugando",(d,w)->{paused=false;menuOpen=false;})
            .setNegativeButton("Cerrar sala",(d,w)->{ closeRoom(); paused=false; menuOpen=false; })
            .setOnCancelListener(d->{paused=false;menuOpen=false;}).show(); }
    void closeRoom(){ ServerSocket s=server; server=null; netRun=false;
        try{ if(s!=null)s.close(); }catch(Exception e){}
        for(Socket g:new ArrayList<>(guests)) try{g.close();}catch(Exception e){}
        guests.clear(); synchronized(guestSlots){ for(int i=0;i<4;i++)guestSlots[i]=false; }
        for(int p=1;p<4;p++){ for(int i=0;i<16;i++)Native.setButtonPort(p,i,false);
            Native.setAnalog(p,0,0,0); Native.setAnalog(p,1,0,0); }
        toast("Sala cerrada"); }
    void startRoom(){ if(server!=null)return;
        try{ server=new ServerSocket(47831); }catch(Exception e){ toast("Sala error: "+e.getMessage()); return; }
        netRun=true;
        final ServerSocket srv=server;
        new Thread(()->{ try{
                runOnUiThread(()->new AlertDialog.Builder(this).setTitle("👥 Sala WiFi creada")
                    .setMessage("En el otro teléfono: Orange PS1 → ☰ → Unirse a sala WiFi → IP:\n\n"+localIp()
                        +"\n\nHasta 3 invitados (jugadores 2-4), misma WiFi. Tú eres jugador 1.")
                    .setPositiveButton("Entendido",null).show());
                while(netRun&&server==srv){ Socket g=srv.accept(); g.setTcpNoDelay(true);
                    int found=-1; synchronized(guestSlots){ for(int i=1;i<4;i++) if(!guestSlots[i]){found=i;break;}
                        if(found>0)guestSlots[found]=true; }
                    if(found<0){ g.close(); continue; }
                    guests.add(g); final int port=found; // 1..3 fijo
                    nativeQueue.add(()->Native.setControllerDevice(port,Native.DEV_DUALSHOCK));
                    runOnUiThread(()->toast("👥 Jugador "+(port+1)+" conectado"));
                    new Thread(()->guestReader(g,port)).start(); }
            }catch(Exception e){ if(netRun)runOnUiThread(()->toast("Sala error: "+e.getMessage())); } }).start(); }
    void guestReader(Socket g,int port){ try{ BufferedReader r=new BufferedReader(
            new InputStreamReader(g.getInputStream(),"UTF-8")); String line;
            while(netRun&&(line=r.readLine())!=null){ String[] p=line.split(" ");
                if(p[0].equals("B")&&p.length==3) Native.setButtonPort(port,Integer.parseInt(p[1]),p[2].equals("1"));
                else if(p[0].equals("A")&&p.length==4) Native.setAnalog(port,Integer.parseInt(p[1]),
                    Integer.parseInt(p[2]),Integer.parseInt(p[3])); }
        }catch(Exception e){}
        guests.remove(g); synchronized(guestSlots){ guestSlots[port]=false; }
        for(int i=0;i<16;i++)Native.setButtonPort(port,i,false);
        Native.setAnalog(port,0,0,0); Native.setAnalog(port,1,0,0);
        try{g.close();}catch(Exception e){}
        if(netRun)runOnUiThread(()->toast("👥 Jugador "+(port+1)+" salió")); }
    void sendFrameToGuests(Bitmap bmp){ try{ Bitmap small=Bitmap.createScaledBitmap(bmp,480,360,true);
            ByteArrayOutputStream bos=new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG,55,bos); byte[] data=bos.toByteArray();
            for(Socket g:new ArrayList<>(guests)){ try{ synchronized(g){ OutputStream o=g.getOutputStream();
                    o.write((data.length>>24)&255); o.write((data.length>>16)&255);
                    o.write((data.length>>8)&255); o.write(data.length&255);
                    o.write(data); o.flush(); } }catch(Exception e){ guests.remove(g); } }
        }catch(Exception e){} }
    void sendGuest(String line){ if(guestOut==null)return;
        if(guestSender==null)guestSender=java.util.concurrent.Executors.newSingleThreadExecutor();
        guestSender.execute(()->{ if(guestOut!=null){ guestOut.println(line); guestOut.flush(); } }); }
    void startGuest(){ netRun=true; startMs=System.currentTimeMillis();
        hud.setText("👥 Conectando a "+guestIp+"…");
        new Thread(()->{ try{ guestSocket=new Socket(); guestSocket.connect(new InetSocketAddress(guestIp,47831),8000);
                guestOut=new PrintWriter(new OutputStreamWriter(guestSocket.getOutputStream(),"UTF-8"));
                runOnUiThread(()->hud.setText("👥 En sala de "+guestIp+" · tus botones son jugador 2-4"));
                InputStream in=guestSocket.getInputStream();
                while(netRun){ int len=0; for(int i=0;i<4;i++){ int b=in.read(); if(b<0)throw new Exception("sala cerrada"); len=(len<<8)|b; }
                    if(len<=0||len>2000000)throw new Exception("frame inválido");
                    byte[] data=new byte[len]; int off=0;
                    while(off<len){ int n=in.read(data,off,len-off); if(n<0)throw new Exception("sala cerrada"); off+=n; }
                    final Bitmap bmp=BitmapFactory.decodeByteArray(data,0,len);
                    if(bmp!=null) runOnUiThread(()->screen.setImageBitmap(bmp)); }
            }catch(Exception e){ runOnUiThread(()->{ toast("No se pudo unir: "+e.getMessage()); finish(); }); } }).start(); }

    protected void onActivityResult(int req,int res,Intent data){ super.onActivityResult(req,res,data);
        if(req==REQ_DISC){ paused=false; menuOpen=false;
            if(res==RESULT_OK&&data!=null&&data.getData()!=null){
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
        int id=mapKey(code); if(id>=0){ Native.setButton(id,true); return true; }
        if(code==KeyEvent.KEYCODE_BACK){ showMenu(); return true; } return super.onKeyDown(code,e); }
    public boolean onKeyUp(int code,KeyEvent e){ int id=mapKey(code);
        if(id>=0){ Native.setButton(id,false); return true; } return super.onKeyUp(code,e); }
    int mapKey(int c){ switch(c){
        case KeyEvent.KEYCODE_DPAD_UP:return Native.UP; case KeyEvent.KEYCODE_DPAD_DOWN:return Native.DOWN;
        case KeyEvent.KEYCODE_DPAD_LEFT:return Native.LEFT; case KeyEvent.KEYCODE_DPAD_RIGHT:return Native.RIGHT;
        case KeyEvent.KEYCODE_BUTTON_A:return Native.CRUZ; case KeyEvent.KEYCODE_BUTTON_B:return Native.CIRCULO;
        case KeyEvent.KEYCODE_BUTTON_X:return Native.CUADRADO; case KeyEvent.KEYCODE_BUTTON_Y:return Native.TRIANGULO;
        case KeyEvent.KEYCODE_BUTTON_L1:return Native.L1; case KeyEvent.KEYCODE_BUTTON_R1:return Native.R1;
        case KeyEvent.KEYCODE_BUTTON_L2:return Native.L2; case KeyEvent.KEYCODE_BUTTON_R2:return Native.R2;
        case KeyEvent.KEYCODE_BUTTON_START:return Native.START; case KeyEvent.KEYCODE_BUTTON_SELECT:return Native.SELECT;
        default:return -1; } }
    public boolean onGenericMotionEvent(MotionEvent e){
        if((e.getSource()&InputDevice.SOURCE_JOYSTICK)!=0){
            Native.setAnalog(0,0,dz(e.getAxisValue(MotionEvent.AXIS_X)),dz(e.getAxisValue(MotionEvent.AXIS_Y)));
            Native.setAnalog(0,1,dz(e.getAxisValue(MotionEvent.AXIS_Z)),dz(e.getAxisValue(MotionEvent.AXIS_RZ)));
            return true; } return super.onGenericMotionEvent(e); }

    int dz(float v){ float a=Math.abs(v); if(a<0.15f)return 0;
        float s=(a-0.15f)/0.85f; return (int)((v<0?-s:s)*32767); }
    protected void onPause(){ super.onPause(); if(!guest){paused=true; clearButtons();
            if(audio!=null)try{audio.pause();audio.flush();}catch(Exception e){}} }
    protected void onResume(){ super.onResume(); if(running&&!menuOpen){paused=false;
            if(audio!=null)try{audio.play();}catch(Exception e){}} }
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
            if(emuThread==null||!emuThread.isAlive())Native.unload(); }
        super.onDestroy(); }
}
