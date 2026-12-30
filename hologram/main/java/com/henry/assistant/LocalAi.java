package com.henry.assistant;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.StatFs;
import android.util.Log;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Quantized Apache-2.0 Qwen model. All generation runs locally on CPU; search transmits only a relevant query. */
final class LocalAi {
    static final String NAME="qwen2.5-1.5b-instruct-q4_k_m.gguf";
    static final String URL_MODEL="https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/"+NAME;
    static final long MODEL_SIZE=1117320736L;
    static final String SHA256="6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e";
    static final String USER_AGENT="HenryAndroid/0.6 (local model download)";
    private static volatile boolean libraryLoaded;
    private final Context context;
    private final AiPrompt prompt=new AiPrompt();
    LocalAi(Context context){this.context=context.getApplicationContext();}
    static File modelFile(Context c){return new File(new File(c.getFilesDir(),"henry-ai"),NAME);}
    boolean installed(){return modelFile(context).length()==MODEL_SIZE;}
    boolean canDownload(){ConnectivityManager cm=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);return cm!=null&&cm.getActiveNetwork()!=null&&!cm.isActiveNetworkMetered();}
    static synchronized void loadLibrary(){if(!libraryLoaded){System.loadLibrary("henryllm");libraryLoaded=true;}}
    private static String hash(File f,BooleanSupplier current)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(!current.getAsBoolean())throw new InterruptedIOException("Cancelled");md.update(b,0,n);}}
        StringBuilder out=new StringBuilder();for(byte b:md.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    File ensureModel(BooleanSupplier current,boolean meteredAllowed)throws Exception{
        File f=modelFile(context);if(installed())return f;
        if(!meteredAllowed&&!canDownload())throw new IOException("WIFI_REQUIRED");
        File folder=f.getParentFile();if(!folder.mkdirs()&&!folder.isDirectory())throw new IOException("Model folder unavailable");
        File part=new File(folder,NAME+".part");long offset=part.length();
        if(offset>MODEL_SIZE){part.delete();offset=0;}
        if(new StatFs(folder.getAbsolutePath()).getAvailableBytes()<MODEL_SIZE-offset+64*1024*1024)throw new IOException("STORAGE_REQUIRED");
        if(offset<MODEL_SIZE){
            HttpURLConnection c=(HttpURLConnection)new URL(URL_MODEL).openConnection();c.setConnectTimeout(20000);c.setReadTimeout(20000);c.setRequestProperty("User-Agent",USER_AGENT);c.setRequestProperty("Accept-Encoding","identity");c.setInstanceFollowRedirects(true);
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-");
            try{
                int status=c.getResponseCode();if(status!=200&&status!=206)throw new IOException("Download HTTP "+status);
                if(status==206){String range=c.getHeaderField("Content-Range");if(range==null||!range.startsWith("bytes "+offset+"-"))throw new IOException("Invalid download range");}
                else offset=0;
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(part,offset>0)){
                    byte[] b=new byte[65536];int n;long total=offset,lastNetworkCheck=offset;while((n=in.read(b))!=-1){
                        if(!current.getAsBoolean())throw new InterruptedIOException("Cancelled");
                        if(total-lastNetworkCheck>1024*1024){if(!meteredAllowed&&!canDownload())throw new IOException("WIFI_REQUIRED");lastNetworkCheck=total;}
                        total+=n;if(total>MODEL_SIZE)throw new IOException("Invalid model length");out.write(b,0,n);
                    }
                }
            }finally{c.disconnect();}
        }
        if(part.length()!=MODEL_SIZE)throw new IOException("Model download incomplete");
        if(!SHA256.equals(hash(part,current))){part.delete();throw new IOException("Model verification failed");}
        if(!part.renameTo(f))throw new IOException("Model install failed");Log.i("HenryAI","HENRY_LLM_MODEL_VERIFIED bytes="+f.length());return f;
    }
    String reply(String question,BooleanSupplier current)throws Exception{
        if(!installed())throw new IOException("Model not installed");
        WebKnowledge.Result r=WebKnowledge.wantsSearch(question)?WebKnowledge.search(question):new WebKnowledge.Result("","");
        if(!current.getAsBoolean())throw new InterruptedIOException("Cancelled");
        if(WebKnowledge.currentInfo(question)&&!r.available())return "Не удалось получить свежие сведения из интернета. Попробуйте позже.";
        String response=generateRussian(modelFile(context),prompt,question,r.provider,r.excerpts,160);
        if(response.isEmpty())throw new IOException("Empty model answer");
        if(!current.getAsBoolean())throw new InterruptedIOException("Cancelled");
        prompt.remember(question,response);
        if(r.available())response+=" Источник: "+r.provider+".";
        return response;
    }
    static String generateRussian(File model,AiPrompt prompt,String question,String provider,String evidence,int tokens)throws Exception{
        String raw=generate(model,prompt.build(question,provider,evidence),tokens);
        if(!AiPrompt.mostlyNonRussian(raw))return raw;
        // A small multilingual model sometimes ignores the response language;
        // request a genuine second-pass translation, not a hardcoded answer.
        String translated=generate(model,new AiPrompt().build("Переведи на русский язык следующий ответ, сохрани смысл, без пояснений: "+AiPrompt.safe(raw,360),"",""),tokens);
        if(translated.isEmpty()||AiPrompt.mostlyNonRussian(translated))throw new IOException("Model did not produce Russian response");
        return translated;
    }
    static String generate(File model,String prompt,int tokens)throws Exception{
        loadLibrary();nativeResetCancel();byte[] raw=nativeGenerate(model.getAbsolutePath().getBytes(StandardCharsets.UTF_8),prompt.getBytes(StandardCharsets.UTF_8),Math.min(4,Math.max(1,Runtime.getRuntime().availableProcessors()-1)),tokens);
        if(raw==null)throw new IOException("No native response");return AiPrompt.answer(new String(raw,StandardCharsets.UTF_8));
    }
    static void cancel(){if(libraryLoaded)nativeCancel();}
    static native void nativeCancel();
    static native void nativeResetCancel();
    static native byte[] nativeGenerate(byte[] path,byte[] prompt,int threads,int limit)throws IOException;
}
