package com.zakponeck.orangeps1;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.*;

public class EmulatorActivity extends Activity {
    File game, systemDir, saveDir, statesDir;
    volatile boolean running=false, paused=false;
    Thread emuThread; AudioTrack audio;
    Bitmap bitmap; ByteBuffer frameBuf;
    ImageView screen; TextView hud;
    SharedPreferences prefs; Vibrator vib;
    int speed=1; long startMs; int frames=0; long fpsMs;
    static final int REQ_DISC=20;

    protected void onCreate(Bundle b){ super.onCreate(b);
        prefs=getSharedPreferences("orangeps1",MODE_PRIVATE);
        vib=(Vibrator)getSystemService(VIBRATOR_SERVICE);
        game=new File(getIntent().getStringExtra("game"));
        File base=getExternalFilesDir(null); if(base==null)base=getFilesDir();
        systemDir=new File(base,"system"); saveDir=new File(base,"saves"); statesDir=new File(base,"states");
        for(File f:new File[]{systemDir,saveDir,statesDir})f.mkdirs();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        buildUi(); startEmu();
    }
    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
    int ctrl(){ int s=prefs.getInt("ctrlsize",0); return s==1?72:(s==2?52:62); }

    void buildUi(){
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        screen=new ImageView(this); screen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        hud=new TextView(this); hud.setTextColor(0xFFFFC24D); hud.setTextSize(13);
        hud.setBackgroundColor(0x66000000); hud.setPadding(14,6,14,6);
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
        if(prefs.getBoolean("sticks",true)){
            root.addView(stick(0,"L3"),bottomParams(Gravity.LEFT,150,18));
            root.addView(stick(1,"R3"),bottomParams(Gravity.RIGHT,150,18));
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
        b.setOnTouchListener((v,e)->{ if(e.getAction()==MotionEvent.ACTION_DOWN){ Native.setButton(id,true); buzz(); }
            else if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL) Native.setButton(id,false);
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
        t.setLayoutParams(new FrameLayout.LayoutParams(dp(92),dp(92)));
        t.setOnTouchListener((v,e)->{ float cx=v.getWidth()/2f, cy=v.getHeight()/2f;
            float dx=(e.getX()-cx)/cx, dy=(e.getY()-cy)/cy;
            if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL){ Native.setAnalog(0,index,0,0); }
            else Native.setAnalog(0,index,(int)(clamp(dx)*32767),(int)(clamp(dy)*32767));
            return true; }); return t; }
    float clamp(float v){ return Math.max(-1,Math.min(1,v)); }

    void applyOptions(){
        Native.setCoreOption("pcsx_rearmed_bios","auto");
        Native.setCoreOption("pcsx_rearmed_neon_enhancement_enable",prefs.getBoolean("enhance",false)?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_dithering",prefs.getBoolean("dither",true)?"enabled":"disabled");
        Native.setCoreOption("pcsx_rearmed_frameskip_type",prefs.getBoolean("frameskip",false)?"auto":"disabled");
        Native.setCoreOption("pcsx_rearmed_multitap",prefs.getBoolean("multitap",false)?"enabled":"disabled");
        int region=prefs.getInt("region",0);
        Native.setCoreOption("pcsx_rearmed_region",region==1?"ntsc":(region==2?"pal":"auto"));
    }
    void startEmu(){
        String core=new File(getApplicationInfo().nativeLibraryDir,"libpcsx.so").getAbsolutePath();
        applyOptions();
        if(!Native.loadCore(core,systemDir.getAbsolutePath(),saveDir.getAbsolutePath())){
            toast("No se pudo cargar el núcleo PCSX"); finish(); return; }
        applyOptions();
        if(!Native.loadGame(game.getAbsolutePath())){
            toast("No se pudo abrir el juego. Revisa BIOS y formato (ISO/BIN+CUE/CHD/PBP)."); Native.unload(); finish(); return; }
        int pad=prefs.getInt("pad",0);
        Native.setControllerDevice(0,pad==1?Native.DEV_STANDARD:(pad==2?Native.DEV_ANALOG:Native.DEV_DUALSHOCK));
        frameBuf=ByteBuffer.allocateDirect(1280*1024*2).order(ByteOrder.nativeOrder());
        int rate=Native.sampleRate(); if(rate<8000)rate=44100;
        int min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        audio=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,Math.max(min,16384),AudioTrack.MODE_STREAM);
        audio.play(); running=true; startMs=System.currentTimeMillis(); fpsMs=startMs;
        emuThread=new Thread(this::loop); emuThread.start();
        toast("▶ "+game.getName());
    }
    void loop(){ short[] abuf=new short[4096];
        while(running){ if(paused){ try{Thread.sleep(80);}catch(Exception e){} continue; }
            long t0=System.nanoTime();
            for(int i=0;i<speed;i++) Native.runFrame();
            int wh=Native.copyFrame(frameBuf); int w=wh&0xFFFF,h=(wh>>16)&0xFFFF;
            if(w>0&&h>0){ if(bitmap==null||bitmap.getWidth()!=w||bitmap.getHeight()!=h)
                    bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.RGB_565);
                frameBuf.rewind(); bitmap.copyPixelsFromBuffer(frameBuf);
                final Bitmap bmp=bitmap; runOnUiThread(()->screen.setImageBitmap(bmp)); }
            int n; while((n=Native.drainAudio(abuf))>0) if(audio!=null) audio.write(abuf,0,n);
            frames++; long now=System.currentTimeMillis();
            if(now-fpsMs>=1000){ final int fps=frames; frames=0; fpsMs=now;
                runOnUiThread(()->hud.setText(fps+" FPS · "+game.getName())); }
            long elapsed=(System.nanoTime()-t0)/1000000; long target=speed>1?8:16;
            if(elapsed<target) try{Thread.sleep(target-elapsed);}catch(Exception e){}
        } }
    void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }

    void showMenu(){ paused=true;
        String[] items={"↺ Reiniciar juego","💾 Guardar estado","📂 Cargar estado","💿 Cambiar disco",
            "⏩ Velocidad: "+speed+"x","📸 Captura","▶ Seguir jugando","🚪 Salir"};
        new AlertDialog.Builder(this).setTitle(game.getName()).setItems(items,(d,w)->{
            if(w==0) new AlertDialog.Builder(this).setTitle("↺ Reiniciar juego")
                .setMessage("¿Reiniciar? Se pierde el progreso no guardado. Memory card y estados se conservan.")
                .setPositiveButton("Reiniciar",(a,b)->{ Native.reset(); paused=false; toast("Juego reiniciado"); })
                .setNegativeButton("Cancelar",(a,b)->paused=false).show();
            else if(w==1) stateMenu(true);
            else if(w==2) stateMenu(false);
            else if(w==3){ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*"); startActivityForResult(i,REQ_DISC); }
            else if(w==4){ speed=speed>=3?1:speed+1; paused=false; toast("Velocidad "+speed+"x"); }
            else if(w==5){ capture(); paused=false; }
            else if(w==6) paused=false;
            else finish();
        }).setOnCancelListener(d->paused=false).show(); }
    File stateFile(int slot){ return new File(statesDir,game.getName()+".state"+slot); }
    void stateMenu(boolean save){ String[] items=new String[10];
        for(int i=0;i<10;i++){ File f=stateFile(i);
            items[i]="Estado "+(i+1)+(f.exists()?" · "+new java.text.SimpleDateFormat("dd/MM HH:mm").format(new Date(f.lastModified())):" · vacío"); }
        new AlertDialog.Builder(this).setTitle(save?"💾 Guardar estado":"📂 Cargar estado").setItems(items,(d,w)->{
            if(save){ byte[] data=Native.serialize();
                if(data==null){ toast("Este juego no permite estado ahora"); }
                else try(FileOutputStream o=new FileOutputStream(stateFile(w))){ o.write(data); toast("Estado "+(w+1)+" guardado"); }
                     catch(Exception e){ toast("Error al guardar"); } }
            else { File f=stateFile(w); if(!f.exists()) toast("Estado vacío");
                else try{ byte[] data=new byte[(int)f.length()];
                    try(FileInputStream in=new FileInputStream(f)){ int off=0,n; while((n=in.read(data,off,data.length-off))>0)off+=n; }
                    toast(Native.unserialize(data)?"Estado "+(w+1)+" cargado":"No se pudo cargar"); }
                     catch(Exception e){ toast("Error al cargar"); } }
            paused=false; }).setOnCancelListener(d->paused=false).show(); }
    void capture(){ if(bitmap==null)return; try{
        File dir=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),"OrangePS1"); dir.mkdirs();
        File out=new File(dir,"ps1_"+System.currentTimeMillis()+".png");
        try(FileOutputStream o=new FileOutputStream(out)){ bitmap.compress(Bitmap.CompressFormat.PNG,100,o); }
        toast("Captura guardada en Pictures/OrangePS1"); }catch(Exception e){ toast("No se pudo guardar captura"); } }

    protected void onActivityResult(int req,int res,Intent data){ super.onActivityResult(req,res,data);
        if(req==REQ_DISC){ paused=false;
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
            Native.setAnalog(0,0,(int)(e.getAxisValue(MotionEvent.AXIS_X)*32767),(int)(e.getAxisValue(MotionEvent.AXIS_Y)*32767));
            Native.setAnalog(0,1,(int)(e.getAxisValue(MotionEvent.AXIS_Z)*32767),(int)(e.getAxisValue(MotionEvent.AXIS_RZ)*32767));
            return true; } return super.onGenericMotionEvent(e); }

    protected void onPause(){ super.onPause(); paused=true; }
    protected void onResume(){ super.onResume(); if(running)paused=false; }
    protected void onDestroy(){ running=false;
        long played=System.currentTimeMillis()-startMs;
        prefs.edit().putLong("play_"+game.getName(),prefs.getLong("play_"+game.getName(),0)+played).apply();
        try{ if(emuThread!=null)emuThread.join(600); }catch(Exception e){}
        if(audio!=null){ audio.stop(); audio.release(); }
        Native.unload(); super.onDestroy(); }
}
