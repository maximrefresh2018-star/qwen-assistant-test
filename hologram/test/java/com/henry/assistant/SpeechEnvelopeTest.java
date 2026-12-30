package com.henry.assistant;
import org.junit.Test;
import static org.junit.Assert.*;
public class SpeechEnvelopeTest {
    @Test public void actualPcmEnergy(){
        SpeechEnvelope e=new SpeechEnvelope();
        e.reset("a",16000,1,true);
        byte[] pcm=new byte[1600]; // two 25ms windows; silent then loud
        for(int i=800;i<pcm.length;i+=2){pcm[i]=0;pcm[i+1]=64;}
        e.append("a",pcm);
        assertTrue(e.hasData("a"));
        assertEquals(0f,e.at("a",0),0.001f);
        assertTrue(e.at("a",25)>.95f);
        assertEquals(-1f,e.at("wrong",25),0.001f);
        assertEquals(0f,e.at("a",100),0.001f);
    }
}
