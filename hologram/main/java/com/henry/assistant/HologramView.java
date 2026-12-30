package com.henry.assistant;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.SystemClock;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Random;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * An entirely procedural volumetric amber circuit hologram.
 * Geometry is stable, GPU projected and animated in three dimensions.
 * No film frames, text, controls, waveform, background grids or UI chrome.
 */
public final class HologramView extends GLSurfaceView {
    private volatile String mode = "BOOT";
    private volatile float level;
    public HologramView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        setRenderer(new SphereRenderer());
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        setContentDescription("Генри. Голограмма");
    }
    void state(String mode, String title, String body) {
        this.mode=mode;
        // Accessibility remains available; this is never drawn into the screen.
        setContentDescription("Генри. "+title+". "+body);
    }
    void level(float v){level=Math.min(1f,Math.max(0f,v));}
    String mode(){return mode;}

    private static final String VERTEX =
        "precision highp float; attribute vec3 aPos; attribute vec4 aData;"+
        "uniform float uTime,uPhase,uDrive,uAspect,uScale,uPointScale;"+
        "varying mediump vec3 vColor; varying mediump float vAlpha;"+
        "mat2 spin(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}"+
        "void main(){float layer=aData.y;float seed=aData.z;vec3 p=aPos;"+
        "float a=uPhase*(layer<0.5?0.065:(layer<1.5?-0.12:0.21));"+
        "p.xz=spin(a+layer*0.17)*p.xz;"+
        "p.yz=spin(0.38+0.12*sin(uTime*0.24+layer))*p.yz;"+
        "p.xy=spin(-0.2+0.075*sin(uTime*0.20+layer))*p.xy;"+
        "float wave=0.5+0.5*sin(7.5*p.y+5.0*p.x-uPhase*2.7+seed*0.18);"+
        "float breath=1.0+uDrive*(0.012+0.015*wave)+0.006*sin(uTime*0.9+layer);p*=breath;"+
        "float perspective=3.9/(3.9-p.z);"+
        "gl_Position=vec4(p.x*perspective*uScale,p.y*perspective*uScale*uAspect,0.0,1.0);"+
        "float depth=clamp(0.78+p.z*0.48,0.22,1.0);"+
        "float scan=pow(wave,6.0);float flicker=0.84+0.16*sin(seed*4.0+uTime*2.3);"+
        "float intensity=aData.x*depth*flicker*(1.16+0.48*scan+uDrive*(0.45+0.62*scan));"+
        "float heat=clamp(aData.x*0.72+uDrive*scan*0.38,0.0,1.0);"+
        "vColor=mix(vec3(1.0,0.27,0.025),vec3(1.0,0.83,0.35),heat);"+
        "if(layer>1.5){vColor=mix(vColor,vec3(1.0,0.92,0.53),0.23);}"+
        "vAlpha=clamp(intensity,0.01,0.98);"+
        "gl_PointSize=clamp(aData.w*uPointScale*(0.82+0.40*depth)*(1.0+0.45*uDrive*scan),1.0,90.0);"+
        "}";
    private static final String LINE_FRAGMENT =
        "precision mediump float; varying mediump vec3 vColor; varying mediump float vAlpha;"+
        "void main(){gl_FragColor=vec4(vColor,vAlpha);}";
    private static final String POINT_FRAGMENT =
        "precision mediump float; varying mediump vec3 vColor; varying mediump float vAlpha;"+
        "void main(){float d=length(gl_PointCoord-vec2(0.5))*2.0;"+
        "float aura=exp(-d*d*4.4)*0.37;float center=exp(-d*d*23.0)*0.94;"+
        "float shape=(aura+center)*(1.0-smoothstep(0.8,1.0,d));"+
        "gl_FragColor=vec4(vColor,vAlpha*shape);}";
    private static final class Geometry {
        final ArrayList<Float> lines=new ArrayList<>(300000);
        final ArrayList<Float> points=new ArrayList<>(180000);
        final Random rng=new Random(722031);
        float random(){return rng.nextFloat();}
        float range(float a,float b){return a+(b-a)*random();}
        static float[] shell(float lon,float lat,float radius){
            float q=(float)Math.cos(lat);
            return new float[]{radius*q*(float)Math.cos(lon),radius*(float)Math.sin(lat),
                    radius*q*(float)Math.sin(lon)};
        }
        static float[] mix(float[] a,float[] b,float t){
            return new float[]{a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t,a[2]+(b[2]-a[2])*t};
        }
        void vertex(ArrayList<Float> list,float[] p,float strength,float layer,float seed,float size){
            list.add(p[0]);list.add(p[1]);list.add(p[2]);list.add(strength);
            list.add(layer);list.add(seed);list.add(size);
        }
        void point(float[] p,float strength,float layer,float seed,float size){
            vertex(points,p,strength,layer,seed,size);
        }
        void segment(float[] a,float[] b,float strength,float layer,float seed){
            vertex(lines,a,strength,layer,seed,1);vertex(lines,b,strength,layer,seed,1);
            // Emit sparse tiny glow points along conductors, rather than a second
            // expensive full-screen blur or software renderer.
            float dx=b[0]-a[0],dy=b[1]-a[1],dz=b[2]-a[2];
            int samples=Math.min(9,Math.max(1,(int)(Math.sqrt(dx*dx+dy*dy+dz*dz)*95)));
            for(int i=0;i<samples;i++){
                float u=(i+.5f)/samples;
                point(mix(a,b,u),strength*.52f,layer,seed,range(3.0f,5.6f));
            }
            if(random()<.38f)point(a,strength,layer,seed,range(5.5f,11.0f));
            if(random()<.055f)point(a,strength*.52f,layer,seed,range(15,27));
        }
        void angularTrace(float lon,float lat,float radius,float strength,float layer){
            float seed=range(0,20);float[] q=shell(lon,lat,radius);
            float dir=random()>.5f?1f:-1f;
            int n=3+rng.nextInt(8);
            for(int j=0;j<n;j++){
                if(j%2==0)lon+=dir*range(.024f,.14f);
                else lat=Math.max(-1.38f,Math.min(1.38f,lat+range(-.16f,.16f)));
                float[] next=shell(lon,lat,radius);
                segment(q,next,strength*range(.55f,1f),layer,seed);
                q=next;
                if(random()<.15f)point(q,strength,layer,seed,range(5,10));
            }
        }
        void arc(float rad,float tilt,float yaw,float start,float length,float layer,float strength,int count){
            float ct=(float)Math.cos(tilt),st=(float)Math.sin(tilt);
            float cy=(float)Math.cos(yaw),sy=(float)Math.sin(yaw);
            float[] prev=null;float seed=range(0,20);
            for(int j=0;j<=count;j++){
                float a=start+length*j/count;
                float x=(float)Math.cos(a)*rad,z=(float)Math.sin(a)*rad;
                float[] p={x*cy+z*ct*sy,z*st,-x*sy+z*ct*cy};
                if(prev!=null)segment(prev,p,strength*range(.62f,1f),layer,seed);
                prev=p;
            }
        }
        Geometry(){
            // Uneven longitude/latitude districts; interlocking circuit channels.
            for(int i=0;i<460;i++){
                float lon=range(0,6.283185f),lat=(float)Math.asin(range(-.98f,.98f));
                float area=(float)(.55+.45*Math.sin(lon*3.0+lat*5.0));
                if(random()>area*.86f+.12f)continue;
                angularTrace(lon,lat,range(.86f,1.01f),range(.23f,.94f),0);
            }
            // Layered segmented rings, incomplete ribs and rectilinear circuit boards.
            for(int i=0;i<52;i++){
                float tilt=range(.12f,2.95f),yaw=range(0,6.28f);
                arc(range(.81f,1.035f),tilt,yaw,range(0,6.28f),range(.22f,1.75f),0,
                        range(.26f,.71f),12+rng.nextInt(36));
            }
            for(int i=0;i<180;i++){
                float lon=range(0,6.283185f),lat=range(-1.25f,1.25f);
                float r=range(.78f,1.0f), seed=range(0,20);
                float[] a=shell(lon,lat,r),b=shell(lon,lat,r-range(.06f,.24f));
                segment(a,b,range(.18f,.65f),0,seed);
                if(random()<.5f)point(a,range(.55f,.96f),0,seed,range(5,10));
            }
            for(int i=0;i<170;i++){
                float r=range(.42f,.76f);angularTrace(range(0,6.28f),range(-1.35f,1.35f),
                        r,range(.18f,.70f),1);
            }
            for(int i=0;i<33;i++){
                float rad=range(.37f,.74f);
                arc(rad,range(.05f,2.9f),range(0,6.28f),range(0,6.28f),
                        range(.65f,3.25f),1,range(.44f,.83f),28);
            }
            // Thin bright concentric bands and a small active inner core.
            for(int i=0;i<32;i++){
                float rad=range(.09f,.32f);
                arc(rad,range(.05f,3.1f),range(0,6.28f),range(0,6.28f),range(1.2f,4.7f),
                        2,range(.55f,.97f),24);
            }
            for(int i=0;i<340;i++){
                float[] p=shell(range(0,6.28f),(float)Math.asin(range(-1,1)),range(.02f,.19f));
                point(p,range(.4f,.95f),2,range(0,20),range(3.0f,11));
            }
            for(int i=0;i<24;i++){
                float[] p=shell(range(0,6.28f),range(-1.5f,1.5f),range(.015f,.088f));
                point(p,range(.16f,.38f),2,range(0,20),range(16,45));
            }
            // Sparse sparks outside the main contour, never UI markings.
            for(int i=0;i<110;i++){
                float[] p=shell(range(0,6.28f),range(-1.4f,1.4f),range(1.01f,1.07f));
                point(p,range(.12f,.44f),0,range(0,20),range(1.4f,4));
            }
        }
        static FloatBuffer buffer(ArrayList<Float> a){
            FloatBuffer out=ByteBuffer.allocateDirect(a.size()*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            for(float f:a)out.put(f);
            out.flip();return out;
        }
    }
    private final class SphereRenderer implements Renderer {
        int lineProgram,pointProgram;
        int lineVbo,pointVbo;
        int lineCount,pointCount;
        int w,h; long prev,reportStart; int frames;
        float phase=0,drive=0,t=0;
        @Override public void onSurfaceCreated(GL10 unused,EGLConfig config){
            GLES20.glClearColor(0,0,0,1);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE);
            lineProgram=program(VERTEX,LINE_FRAGMENT);
            pointProgram=program(VERTEX,POINT_FRAGMENT);
            Geometry g=new Geometry();
            lineCount=g.lines.size()/7;pointCount=g.points.size()/7;
            int[] buffers=new int[2];GLES20.glGenBuffers(2,buffers,0);
            lineVbo=buffers[0];pointVbo=buffers[1];
            upload(lineVbo,Geometry.buffer(g.lines));
            upload(pointVbo,Geometry.buffer(g.points));
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
            prev=reportStart=SystemClock.uptimeMillis();frames=0;
        }
        @Override public void onSurfaceChanged(GL10 unused,int width,int height){
            w=width;h=height;
            GLES20.glViewport(0,0,width,height);
        }
        @Override public void onDrawFrame(GL10 unused){
            if(w<=0||h<=0)return;
            long now=SystemClock.uptimeMillis();
            float dt=Math.min(.10f,Math.max(0,(now-prev)*.001f));prev=now;t+=dt;
            String m=mode;float base=m.equals("SPEAK")?.26f:m.equals("LISTEN")?.13f:0f;
            float target=Math.max(base,level*(m.equals("IDLE")?.25f:1f));
            drive+=(target-drive)*(1f-(float)Math.exp(-dt*8f));
            phase+=dt*(1.0f+drive*1.35f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            float aspect=(float)w/h;
            float scale=.82f/Math.max(1f,aspect);
            GLES20.glLineWidth(1f);
            draw(lineProgram,lineVbo,lineCount,GLES20.GL_LINES,aspect,scale);
            draw(pointProgram,pointVbo,pointCount,GLES20.GL_POINTS,aspect,scale);
            frames++;
            if(now-reportStart>=3000){
                android.util.Log.i("HenryRender",String.format(java.util.Locale.US,"HENRY_GPU_FPS=%.1f frames=%d",(frames*1000f)/(now-reportStart),frames));
                frames=0;reportStart=now;
            }
        }
        void upload(int vbo,FloatBuffer data){
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER,data.remaining()*4,data,GLES20.GL_STATIC_DRAW);
        }
        void draw(int prog,int vbo,int count,int topology,float aspect,float scale){
            GLES20.glUseProgram(prog);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,"uTime"),t);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,"uPhase"),phase);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,"uDrive"),drive);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,"uAspect"),aspect);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,"uScale"),scale);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,"uPointScale"),Math.max(.7f,Math.min(w,h)/720f));
            int pos=GLES20.glGetAttribLocation(prog,"aPos"),data=GLES20.glGetAttribLocation(prog,"aData");
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,28,0);
            GLES20.glVertexAttribPointer(data,4,GLES20.GL_FLOAT,false,28,12);
            GLES20.glEnableVertexAttribArray(pos);GLES20.glEnableVertexAttribArray(data);
            GLES20.glDrawArrays(topology,0,count);
            GLES20.glDisableVertexAttribArray(pos);GLES20.glDisableVertexAttribArray(data);GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
        }
    }
    private static int shader(int type,String source){
        int id=GLES20.glCreateShader(type);
        GLES20.glShaderSource(id,source);GLES20.glCompileShader(id);
        int[] ok={0};GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalStateException(GLES20.glGetShaderInfoLog(id));
        return id;
    }
    private static int program(String vertex,String fragment){
        int p=GLES20.glCreateProgram(),v=shader(GLES20.GL_VERTEX_SHADER,vertex),f=shader(GLES20.GL_FRAGMENT_SHADER,fragment);
        GLES20.glAttachShader(p,v);GLES20.glAttachShader(p,f);GLES20.glLinkProgram(p);
        int[] ok={0};GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalStateException(GLES20.glGetProgramInfoLog(p));
        GLES20.glDeleteShader(v);GLES20.glDeleteShader(f);return p;
    }
}
