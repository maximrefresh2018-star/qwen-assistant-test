package com.henry.assistant;
import org.junit.Test;
import static org.junit.Assert.*;
public class HologramRotationTest {
    @Test public void twoAxisDragAndInertia(){
        HologramRotation r=new HologramRotation();r.begin();r.drag(.4f,-.2f,.04f);
        assertEquals(.4f,r.yaw,.0001f);assertEquals(-.2f,r.pitch,.0001f);
        r.end();float old=r.yaw;r.step(.016f);assertTrue(r.yaw>old);
        for(int i=0;i<200;i++)r.step(.016f);
        assertEquals(0f,r.vYaw,.02f);assertEquals(0f,r.vPitch,.02f);
    }
    @Test public void cancelStopsInertia(){
        HologramRotation r=new HologramRotation();r.begin();r.drag(1f,2f,.02f);
        r.cancel();float y=r.yaw,p=r.pitch;r.step(.1f);
        assertEquals(y,r.yaw,0f);assertEquals(p,r.pitch,0f);
    }
}
