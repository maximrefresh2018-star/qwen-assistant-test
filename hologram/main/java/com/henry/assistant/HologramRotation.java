package com.henry.assistant;

/** A touch-driven orientation in radians. All mutations run on the GL thread. */
final class HologramRotation {
    float yaw,pitch,vYaw,vPitch;
    boolean active;
    void begin(){active=true;vYaw=vPitch=0f;}
    void drag(float dx,float dy,float dt){
        if(!active)return;
        yaw=wrap(yaw+dx);pitch=wrap(pitch+dy);
        float seconds=Math.max(.008f,Math.min(.1f,dt));
        vYaw=clamp(dx/seconds);vPitch=clamp(dy/seconds);
    }
    void end(){active=false;}
    void cancel(){active=false;vYaw=vPitch=0f;}
    void step(float dt){
        if(active)return;
        dt=Math.max(0f,Math.min(.1f,dt));
        yaw=wrap(yaw+vYaw*dt);pitch=wrap(pitch+vPitch*dt);
        float damp=(float)Math.exp(-dt*5.2f);vYaw*=damp;vPitch*=damp;
        if(Math.abs(vYaw)<.015f)vYaw=0f;
        if(Math.abs(vPitch)<.015f)vPitch=0f;
    }
    static float clamp(float a){return Math.max(-7f,Math.min(7f,a));}
    static float wrap(float a){return (float)Math.IEEEremainder(a,2*Math.PI);}
}
