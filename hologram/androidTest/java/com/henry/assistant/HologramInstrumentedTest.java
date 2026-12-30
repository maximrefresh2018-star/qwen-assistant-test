package com.henry.assistant;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.Window;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.json.JSONObject;
import java.io.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class HologramInstrumentedTest {
    private void save(Bitmap bitmap,String name)throws Exception {
        Context c=ApplicationProvider.getApplicationContext();
        File d=new File(c.getExternalFilesDir(null),"qa");d.mkdirs();
        try(OutputStream o=new FileOutputStream(new File(d,name))){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,o));}
    }
    private Bitmap shot() {
        Bitmap b=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull(b);assertTrue(b.getWidth()>300);return b;
    }
    @Test public void actualRendererAndNativeModel()throws Exception {
        Context c=ApplicationProvider.getApplicationContext();
        Intent intent=new Intent(c,MainActivity.class).putExtra("qa_preview",true);
        HandlerThread thread=new HandlerThread("frame-metrics");thread.start();
        List<Long> totals=Collections.synchronizedList(new ArrayList<>());
        Window.OnFrameMetricsAvailableListener fm=(window,metrics,dropped)->{
            if(metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME)==0)totals.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION));
        };
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(intent)){
            scene.onActivity(a->a.getWindow().addOnFrameMetricsAvailableListener(fm,new Handler(thread.getLooper())));
            SystemClock.sleep(900);
            Bitmap first=shot();save(first,"idle.png");
            SystemClock.sleep(700);Bitmap second=shot();save(second,"idle_motion.png");
            assertEquals(first.getWidth(),second.getWidth());assertEquals(first.getHeight(),second.getHeight());
            int different=0;
            for(int y=first.getHeight()/4;y<first.getHeight()*3/4;y+=6)
                for(int x=20;x<first.getWidth()-20;x+=6)if(first.getPixel(x,y)!=second.getPixel(x,y))different++;
            assertTrue("animation must visibly move: "+different,different>100);
            first.recycle();second.recycle();
            scene.onActivity(a->a.qaState("LISTEN","СЛУШАЮ ВАС","Назовите команду",.65f));SystemClock.sleep(900);save(shot(),"listening.png");
            scene.onActivity(a->a.qaState("SPEAK","ОТВЕЧАЮ","Здравствуйте. Система готова к работе.",.85f));SystemClock.sleep(1200);save(shot(),"speaking.png");
            int before=totals.size();long measureStart=SystemClock.elapsedRealtime();
            SystemClock.sleep(3000);double elapsed=(SystemClock.elapsedRealtime()-measureStart)/1000.0;
            double frameRate=(totals.size()-before)/elapsed;
            scene.onActivity(a->a.getWindow().removeOnFrameMetricsAvailableListener(fm));
            List<Long> snapshot; synchronized(totals){snapshot=new ArrayList<>(totals);}
            Collections.sort(snapshot);assertTrue("frame metrics sample missing",snapshot.size()>30);
            double p50=snapshot.get(snapshot.size()/2)/1e6,p95=snapshot.get((int)(.95*(snapshot.size()-1)))/1e6;
            System.out.printf(java.util.Locale.US,"HENRY_RENDER_QA frames=%d median_ms=%.2f p95_ms=%.2f emulator_fps=%.1f changed_pixels=%d%n",snapshot.size(),p50,p95,frameRate,different);
            File[] modelPath=new File[1];scene.onActivity(a->{try{modelPath[0]=a.prepareModel();}catch(IOException e){throw new RuntimeException(e);}});
            assertNotNull(modelPath[0]);
            try(Model m=new Model(modelPath[0].getAbsolutePath());Recognizer r=new Recognizer(m,16000f)){
                byte[] pcm=new byte[3200];
                // Native model must accept real signed 16-bit PCM, no network.
                for(int i=0;i<12;i++)r.acceptWaveForm(pcm,pcm.length);
                String silent=new JSONObject(r.getFinalResult()).optString("text");
                assertTrue("silence must not trigger assistant",!VoiceLogic.hasWake(silent));
                System.out.println("HENRY_NATIVE_ASR_READY silence_no_wake=true");
            }
        }finally{thread.quitSafely();}
    }
}
