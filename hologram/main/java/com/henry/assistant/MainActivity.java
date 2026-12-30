package com.henry.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Build;
import android.graphics.Color;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.View;
import android.view.WindowManager;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground microphone, private local LLM, optional keyless public web lookup. No stored audio. */
public class MainActivity extends Activity {
    private static final int RATE=16000, MIC_PERMISSION=71;
    private static final Locale RU=new Locale("ru","RU");
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private HologramView holo;
    private LocalAi ai;
    private Runnable pendingAfterSpeech;
    private TextToSpeech tts;
    private boolean voiceReady, permissionAsked, speaking, preview, permissionDenied;
    private volatile boolean foreground, destroyed;
    private volatile int generation;
    private Model model; // owned by io thread
    private String utteranceId="";
    private int replyId;
    private final SpeechEnvelope speechEnvelope=new SpeechEnvelope();
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        WindowManager.LayoutParams lp=getWindow().getAttributes();lp.preferredRefreshRate=60f;getWindow().setAttributes(lp);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        if(Build.VERSION.SDK_INT>=29){
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        getWindow().getDecorView().setBackgroundColor(Color.BLACK);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        holo=new HologramView(this);setContentView(holo);
        immersive();
        preview=BuildConfig.DEBUG && getIntent().getBooleanExtra("qa_preview",false);
        if(preview){
            String m=getIntent().getStringExtra("qa_state");
            if("LISTEN".equals(m)){state("LISTEN","СЛУШАЮ ВАС","Назовите команду");holo.level(.65f);}
            else if("SPEAK".equals(m)){state("SPEAK","ОТВЕЧАЮ","Здравствуйте. Система готова к работе.");holo.level(.85f);}
            else state("IDLE","СИСТЕМА В ОЖИДАНИИ","Скажите «Генри» или «Джарвис»");
            return;
        }
        ai=new LocalAi(this);
        tts=new TextToSpeech(this,result->{
            if(destroyed||tts==null)return;
            if(result!=TextToSpeech.SUCCESS)return;
            try {
                Voice best=null;
                for(Voice v:tts.getVoices()){
                    if(v.getLocale().getLanguage().equals("ru")&&!v.isNetworkConnectionRequired()
                            &&(best==null||v.getQuality()>best.getQuality()))best=v;
                }
                voiceReady=best!=null&&tts.setVoice(best)==TextToSpeech.SUCCESS;
                if(voiceReady){tts.setSpeechRate(.91f);tts.setPitch(.91f);}
            }catch(RuntimeException ignored){voiceReady=false;}
        });
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
            @Override public void onBeginSynthesis(String id,int rate,int encoding,int channels){
                speechEnvelope.reset(id,rate,channels,encoding==AudioFormat.ENCODING_PCM_16BIT);
            }
            @Override public void onAudioAvailable(String id,byte[] audio){speechEnvelope.append(id,audio);}
            @Override public void onStart(String id){main.post(()->{
                if(id.equals(utteranceId)&&foreground){holo.level(.35f);tickSpeech(id,SystemClock.elapsedRealtime());}
            });}
            @Override public void onDone(String id){main.post(()->finishSpeech(id));}
            @Override public void onError(String id){main.post(()->finishSpeech(id));}
            @Override public void onRangeStart(String id,int start,int end,int frame){main.post(()->{
                if(id.equals(utteranceId)&&speaking&&foreground&&!speechEnvelope.hasData(id)){holo.level(.68f);main.postDelayed(()->{if(id.equals(utteranceId)&&speaking&&!speechEnvelope.hasData(id))holo.level(.22f);},180);}
            });}
        });
    }
    private void tickSpeech(String id,long playbackStart){
        if(!foreground||!speaking||!id.equals(utteranceId))return;
        float v=speechEnvelope.at(id,SystemClock.elapsedRealtime()-playbackStart);
        if(v>=0)holo.level(v);
        main.postDelayed(()->tickSpeech(id,playbackStart),25);
    }
    private void state(String mode,String title,String body){holo.state(mode,title,body);}
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null){
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            }
        }
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus)immersive();
    }
    @Override protected void onResume(){super.onResume();if(holo!=null)holo.onResume();immersive();}
    @Override protected void onPause(){if(holo!=null)holo.onPause();super.onPause();}
    @Override protected void onStart(){
        super.onStart();foreground=true;
        if(preview)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)startListening();
        else if(!permissionAsked&&!permissionDenied){
            permissionAsked=true;state("BOOT","ДОСТУП К МИКРОФОНУ","Разрешите микрофон один раз, чтобы вызывать меня голосом.");
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_PERMISSION);
        } else state("ERROR","МИКРОФОН НЕДОСТУПЕН","Разрешите микрофон в настройках Android и откройте приложение снова.");
    }
    @Override protected void onStop(){
        foreground=false;generation++;speaking=false;utteranceId="";pendingAfterSpeech=null;LocalAi.cancel();holo.level(0);
        if(tts!=null)tts.stop();
        super.onStop();
    }
    @Override protected void onDestroy(){
        destroyed=true;foreground=false;generation++;pendingAfterSpeech=null;LocalAi.cancel();main.removeCallbacksAndMessages(null);
        if(tts!=null){tts.stop();tts.shutdown();tts=null;}
        io.execute(()->{if(model!=null){model.close();model=null;}});
        io.shutdown();super.onDestroy();
    }
    @Override public void onRequestPermissionsResult(int rc,String[] permissions,int[] results){
        super.onRequestPermissionsResult(rc,permissions,results);
        if(rc!=MIC_PERMISSION)return;
        permissionDenied=results.length==0||results[0]!=PackageManager.PERMISSION_GRANTED;
        if(!permissionDenied&&foreground)startListening();
        else state("ERROR","МИКРОФОН НЕДОСТУПЕН","Разрешите микрофон в настройках Android.");
    }
    private boolean current(int token){return foreground&&!destroyed&&generation==token;}
    private void startListening(){
        if(!foreground||speaking||destroyed||preview)return;
        final int token=++generation;
        state("BOOT","ПОДГОТОВКА СИСТЕМЫ","Локальное распознавание русского языка");
        io.execute(()->capture(token));
    }
    private void postState(int token,String mode,String title,String body){
        main.post(()->{if(current(token))state(mode,title,body);});
    }
    private static String text(String json,String key){try{return new JSONObject(json).optString(key,"");}catch(Exception e){return "";}}
    private void capture(int token){
        AudioRecord audio=null;
        try {
            if(!current(token))return;
            if(model==null)model=new Model(prepareModel(this).getAbsolutePath());
            if(!current(token))return;
            int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Недоступен формат микрофона");
            audio=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,
                    AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,8192));
            if(audio.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Микрофон не инициализирован");
            try(Recognizer rec=new Recognizer(model,RATE)){
                audio.startRecording();
                if(audio.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Не удалось начать запись");
                android.util.Log.i("HenryVoice","HENRY_MIC_READY foreground=true rate=16000");
                postState(token,"IDLE","СИСТЕМА В ОЖИДАНИИ","Скажите «Генри» или «Джарвис»");
                boolean awaiting=false, partialWake=false;
                long deadline=0, lastMeter=0;
                short[] pcm=new short[1600];
                while(current(token)){
                    int n=audio.read(pcm,0,pcm.length);
                    if(n<0)throw new IOException("Микрофон прерван ("+n+")");
                    if(n==0)continue;
                    long now=SystemClock.elapsedRealtime();
                    if(now-lastMeter>=75){
                        double sum=0;for(int i=0;i<n;i++)sum+=(double)pcm[i]*pcm[i];
                        float vol=(float)Math.min(1,Math.sqrt(sum/n)/4800.0);
                        main.post(()->{if(current(token))holo.level(vol);});lastMeter=now;
                    }
                    if(awaiting&&now>deadline){awaiting=false;partialWake=false;rec.reset();postState(token,"IDLE","СИСТЕМА В ОЖИДАНИИ","Скажите «Генри» или «Джарвис»");continue;}
                    if(rec.acceptWaveForm(pcm,n)){
                        String phrase=text(rec.getResult(),"text"), cmd="";
                        if(VoiceLogic.hasWake(phrase)){
                            cmd=VoiceLogic.afterWake(phrase);
                            awaiting=true;deadline=now+10000;
                            postState(token,"LISTEN","СЛУШАЮ ВАС","Назовите команду");
                        }else if(awaiting&&!phrase.trim().isEmpty())cmd=phrase;
                        else if(partialWake){awaiting=true;deadline=now+10000;postState(token,"LISTEN","СЛУШАЮ ВАС","Назовите команду");}
                        partialWake=false;
                        if(!cmd.isEmpty()){
                            final String answerCommand=cmd;
                            main.post(()->{if(current(token))respond(answerCommand);});
                            return; // releases microphone before the next capture, no self-trigger
                        }
                    }else{
                        String partial=text(rec.getPartialResult(),"partial");
                        if(!awaiting&&!partialWake&&VoiceLogic.hasWake(partial)){
                            partialWake=true;
                            postState(token,"LISTEN","СЛУШАЮ ВАС","Назовите команду");
                        }
                        if(awaiting&&!partial.trim().isEmpty())postState(token,"LISTEN","СЛУШАЮ ВАС",partial);
                    }
                }
            }
        }catch(Exception|LinkageError err){
            postState(token,"ERROR","СИСТЕМА НЕ ГОТОВА","Не удалось включить локальное распознавание. "+err.getClass().getSimpleName());
        } finally{
            if(audio!=null){try{audio.stop();}catch(RuntimeException ignored){}audio.release();}
        }
    }
    static synchronized File prepareModel(Context context)throws IOException {
        File root=new File(context.getFilesDir(),"speech-ru-022"), marker=new File(root,".complete");
        if(marker.isFile())return root;
        File tmp=new File(context.getFilesDir(),"speech-ru-copy");
        delete(tmp);delete(root);
        copyAsset(context.getAssets(),"model",tmp);
        if(!new File(tmp,"am/final.mdl").isFile())throw new IOException("Model incomplete");
        try(FileOutputStream f=new FileOutputStream(new File(tmp,".complete"))){f.write(1);}
        if(!tmp.renameTo(root))throw new IOException("Model installation failed");
        return root;
    }
    private static void copyAsset(AssetManager assets,String asset,File dest)throws IOException {
        String[] list=assets.list(asset);
        if(list!=null&&list.length>0){
            if(!dest.mkdirs()&&!dest.isDirectory())throw new IOException("mkdir failed");
            for(String part:list)copyAsset(assets,asset+"/"+part,new File(dest,part));
        }else{
            try(InputStream in=assets.open(asset);OutputStream out=new FileOutputStream(dest)){
                byte[] data=new byte[32768];int n;while((n=in.read(data))!=-1)out.write(data,0,n);
            }
        }
    }
    private static void delete(File f){if(f.isDirectory()){File[] a=f.listFiles();if(a!=null)for(File c:a)delete(c);}if(f.exists())f.delete();}
    private void respond(String command){
        if(!foreground||speaking)return;
        int token=++generation;
        speaking=true;
        String normalized=VoiceLogic.normalize(command);
        if(normalized.equals("время")||normalized.contains("который час")||normalized.contains("сколько времени")){
            speak("Сейчас "+new java.text.SimpleDateFormat("HH:mm",RU).format(new java.util.Date())+".",null);return;
        }
        boolean allowMetered=normalized.startsWith("скачай модель")||normalized.startsWith("загрузи модель");
        if(!ai.installed()){
            if(!allowMetered&&!ai.canDownload()){
                speak("Для первого запуска нужна модель размером один целых одна десятая гигабайта. Подключитесь к вай фай или скажите: Генри, скачай модель, если согласны на мобильный интернет.",null);return;
            }
            speak("Загружаю бесплатную модель Генри. Это один целых одна десятая гигабайта, только один раз. Оставьте приложение открытым.",()->runAi(token,command,allowMetered));
        }else runAi(token,command,allowMetered);
    }
    private void runAi(int token,String command,boolean meteredAllowed){
        if(!current(token))return;
        speaking=true;state("THINK","ОБРАБОТКА","Генри готовит ответ");holo.level(.45f);
        io.execute(()->{
            String result;
            try{
                ai.ensureModel(()->current(token),meteredAllowed);
                if(!current(token))return;
                if(VoiceLogic.normalize(command).startsWith("скачай модель")||VoiceLogic.normalize(command).startsWith("загрузи модель"))result="Модель установлена. Задайте мне вопрос.";
                else result=ai.reply(command,()->current(token));
            }catch(Exception|LinkageError err){
                String msg=err.getMessage();
                if("WIFI_REQUIRED".equals(msg))result="Загрузка приостановлена. Подключитесь к вай фай и повторите вопрос.";
                else if("STORAGE_REQUIRED".equals(msg))result="Недостаточно места. Освободите примерно один целых две десятых гигабайта.";
                else if(!ai.installed())result="Не удалось загрузить модель. Проверьте интернет и повторите команду. Загрузка продолжится с сохранённого места.";
                else result="Не удалось сформировать ответ. Попробуйте ещё раз.";
                android.util.Log.w("HenryAI","HENRY_LLM_ERROR "+err.getClass().getSimpleName());
            }
            final String answer=result;main.post(()->{if(current(token))speak(answer,null);});
        });
    }
    private void speak(String response,Runnable next){
        speaking=true;pendingAfterSpeech=next;holo.level(.25f);state("SPEAK","ОТВЕЧАЮ",response);
        String id="reply-"+(++replyId);utteranceId=id;
        if(voiceReady&&tts!=null&&tts.speak(response,TextToSpeech.QUEUE_FLUSH,null,id)==TextToSpeech.SUCCESS){
            main.postDelayed(()->{if(speaking&&id.equals(utteranceId)){tts.stop();finishSpeech(id);}},60000);
        }else{
            // No fake audio: notify Android if the required Russian voice is absent.
            android.widget.Toast.makeText(this,"Установите русский голос синтеза речи в настройках Android",android.widget.Toast.LENGTH_LONG).show();
            main.postDelayed(()->finishSpeech(id),3000);
        }
    }
    private void finishSpeech(String id){
        if(!speaking||!id.equals(utteranceId))return;
        Runnable next=pendingAfterSpeech;pendingAfterSpeech=null;utteranceId="";holo.level(0);
        if(!foreground||destroyed){speaking=false;return;}
        if(next!=null){next.run();return;}
        speaking=false;startListening();
    }
    // Called solely from debug instrumentation; no audio or mic impersonation.
    void qaState(String mode,String title,String body,float v){
        if(!preview)throw new IllegalStateException("Preview disabled");
        state(mode,title,body);holo.level(v);
    }
    HologramView qaView(){return holo;}
}
