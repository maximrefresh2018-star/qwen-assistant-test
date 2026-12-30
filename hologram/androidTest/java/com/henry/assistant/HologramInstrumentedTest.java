package com.henry.assistant;

import static org.junit.Assert.*;
import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.json.JSONObject;
import java.io.File;

/** Native decoding without ActivityScenario's wait-for-idle on a continuous animation.
 * The actual app renderer is separately measured using adb, with bounded timeouts. */
@RunWith(AndroidJUnit4.class)
public class HologramInstrumentedTest {
    @Test public void actualNativeModel()throws Exception {
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        System.out.println("HENRY_NATIVE_QA begin_model_copy");
        File modelPath=MainActivity.prepareModel(c);
        assertTrue(new File(modelPath,"am/final.mdl").isFile());
        System.out.println("HENRY_NATIVE_QA model_copied");
        try(Model m=new Model(modelPath.getAbsolutePath());Recognizer r=new Recognizer(m,16000f)){
            System.out.println("HENRY_NATIVE_QA recognizer_created");
            byte[] pcm=new byte[3200];
            for(int i=0;i<12;i++)r.acceptWaveForm(pcm,pcm.length);
            String silent=new JSONObject(r.getFinalResult()).optString("text");
            assertFalse("silence must not trigger assistant",VoiceLogic.hasWake(silent));
            System.out.println("HENRY_NATIVE_ASR_READY silence_no_wake=true");
        }
    }
}
