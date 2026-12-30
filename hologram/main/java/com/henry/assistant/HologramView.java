package com.henry.assistant;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.SystemClock;
import android.view.MotionEvent;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Random;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Volumetric amber machine intelligence: independently rotating data platters,
 * luminous solid ribbon tracks, segmented circuitry, and radial speech pulses.
 * Every visual is procedural geometry; no still image or screen UI.
 */
public final class HologramView extends GLSurfaceView {
    private volatile String mode="BOOT";
    private volatile float level;
    private final SphereRenderer renderer;
    private int pointer=-1;
    private float lastX,lastY;
    private long lastTouchTime;
    public HologramView(Context context){
        super(context);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        renderer=new SphereRenderer();
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        setContentDescription("Генри. Голограмма");
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            pointer=event.getPointerId(0);lastX=event.getX();lastY=event.getY();lastTouchTime=event.getEventTime();
            queueEvent(()->renderer.rotation.begin());return true;
        }
        if(action==MotionEvent.ACTION_MOVE&&pointer!=-1){
            int index=event.findPointerIndex(pointer);if(index<0)return true;
            float x=event.getX(index),y=event.getY(index);
            float gain=3.8f/Math.max(1f,Math.min(getWidth(),getHeight()));
            float dx=(x-lastX)*gain,dy=(y-lastY)*gain,dt=(event.getEventTime()-lastTouchTime)*.001f;
            lastX=x;lastY=y;lastTouchTime=event.getEventTime();
            queueEvent(()->renderer.rotation.drag(dx,dy,dt));return true;
        }
        if(action==MotionEvent.ACTION_UP||(action==MotionEvent.ACTION_POINTER_UP&&event.getPointerId(event.getActionIndex())==pointer)){
            boolean stationary=event.getEventTime()-lastTouchTime>120;pointer=-1;queueEvent(()->{if(stationary)renderer.rotation.cancel();else renderer.rotation.end();
                android.util.Log.i("HenryRender","HENRY_TOUCH_ROTATION yaw="+renderer.rotation.yaw+" pitch="+renderer.rotation.pitch);});
            if(action==MotionEvent.ACTION_UP)performClick();return true;
        }
        if(action==MotionEvent.ACTION_CANCEL){pointer=-1;queueEvent(()->renderer.rotation.cancel());return true;}
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    void state(String mode,String title,String body){
        this.mode=mode; setContentDescription("Генри. "+title+". "+body);
    }
    void level(float v){level=Math.min(1f,Math.max(0f,v));}
    String mode(){return mode;}

    // All layers are physically projected onto the screen in real time. The
    // rear geometry is intentionally faded, as in volumetric VFX compositing.
    private static final String COMMON =
        "precision highp float; uniform float uTime,uPhase,uDrive,uAspect,uScale,uPixel,uPointScale,uYaw,uPitch;"+
        "mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}"+
        "float shimmer(vec3 p,float seed){return 0.5+0.5*sin(10.0*p.y+7.0*p.x+4.0*p.z-uPhase*4.4+seed*0.52);}"+
        "vec3 orient(vec3 p,float layer,float seed){"+
        " float speed=layer<0.5?0.34:(layer<1.5?-0.46:(layer<2.5?0.86:-0.23));"+
        " p.xz=rot(uPhase*speed+layer*0.23)*p.xz;"+
        " p.yz=rot(0.36+0.28*sin(uPhase*(0.37+layer*0.045)+layer*1.6)+uDrive*0.22*sin(uPhase*1.1+layer))*p.yz;"+
        " p.xy=rot(-0.25+0.18*sin(uPhase*0.31+layer*0.7))*p.xy;"+
        " float pulse=pow(shimmer(p,seed),4.0);"+
        " float wave=0.012*sin(uTime*2.0+layer)+uDrive*(0.016+0.062*pulse);"+
        " if(layer>2.5)wave+=0.014*sin(uTime*8.0+seed)+uDrive*0.09*pulse;"+
        " p*=1.0+wave;p.xz=rot(uYaw)*p.xz;p.yz=rot(uPitch)*p.yz;float r=length(p);float excess=max(0.0,r-0.98);float bounded=min(r,0.98)+0.047*excess/(0.047+excess);return p*(bounded/max(r,0.00001));"+
        "}"+
        "vec2 screen(vec3 p){return p.xy*(4.4/(4.4-p.z))*uScale;}"+
        "float brightness(vec3 p,float strength,float seed,float layer){"+
        "float depth=0.05+0.95*smoothstep(-0.54,0.49,p.z);"+
        "if(layer>1.5&&layer<2.5)depth=max(depth,0.72);"+
        "float pulse=pow(shimmer(p,seed),5.0);"+
        "float flick=0.80+0.20*sin(uTime*(2.0+0.23*mod(seed,5.0))+seed*4.2);"+
        "return clamp(strength*depth*(0.89+0.65*pulse+uDrive*(0.40+1.25*pulse))*flick,0.008,1.0);"+
        "}"+
        "vec3 tint(float heat,float layer){return mix(vec3(1.0,0.25,0.024),vec3(1.0,0.69,0.22),clamp(heat+(layer==2.0?0.16:0.0),0.0,1.0));}";

    // GPU ribbon expansion: two triangles with a soft glowing edge and a
    // distinct luminous centre. The size is measured in screen pixels rather
    // than relying on unsupported wide GL_LINES hardware.
    private static final String RIBBON_VERTEX=COMMON+
        "attribute vec3 aPos,aEnd; attribute vec4 aData; attribute vec2 aCorner;"+
        "varying mediump vec3 vColor; varying mediump float vAlpha,vCross,vPulse,vAlong;"+
        "void main(){float layer=aData.y;float seed=aData.z;"+
        "vec3 p=orient(aPos,layer,seed);vec3 q=orient(aEnd,layer,seed);"+
        "vec2 s=screen(p),e=screen(q),d=e-s;vec2 n=vec2(-d.y,d.x)/max(0.00002,length(d));"+
        "vec3 world=mix(p,q,aCorner.y);"+
        "float pulse=pow(shimmer(world,seed),4.0);"+
        "float thick=mix(2.6,5.0,smoothstep(6.0,12.0,aData.w));if(layer==2.0)thick=min(thick,2.4);float width=aData.w*uPointScale*thick*(0.58+0.26*pulse+uDrive*0.16);"+
        "vec2 center=mix(s,e,aCorner.y);float fit=max(1.0,uAspect);float fringe=min(uPixel*width,min(0.145,max(0.012,0.972-length(center)*fit))/fit);vec2 xy=center+n*aCorner.x*fringe;"+
        "gl_Position=vec4(xy*vec2(1.0,uAspect),0.0,1.0);"+
        "vCross=aCorner.x;vPulse=pulse;vAlong=aCorner.y;"+
        "vColor=tint(aData.x*0.68+pulse*0.34+uDrive*0.22,layer);"+
        "vAlpha=brightness(world,aData.x,seed,layer);"+
        "}";
    private static final String RIBBON_FRAGMENT=
        "precision mediump float; uniform float uDetail; varying vec3 vColor; varying float vAlpha,vCross,vPulse,vAlong;"+
        "void main(){float d=abs(vCross);"+
        "float core=1.0-smoothstep(0.36,0.61,d);float glow=exp(-d*d*3.6)*0.25;"+
        "float endGlow=0.64+0.36*smoothstep(0.0,0.18,min(vAlong,1.0-vAlong));float shape=(core*0.89+glow)*(1.0-smoothstep(0.73,1.0,d))*endGlow;"+
        "float filament=1.0-smoothstep(0.045,0.135,abs(d-0.34));float channels=0.5+0.5*cos(vAlong*37.699);float detail=1.0+uDetail*(0.25*filament*channels-0.075*(1.0-channels));gl_FragColor=vec4(vColor,vAlpha*shape*detail);}";
    // Each spark is now an independent camera-facing six-vertex mesh.
    // The full-resolution shader resolves its core, halo and diffraction;
    // unlike GL_POINTS, these billboards have no hardware point-size ceiling.
    private static final String POINT_VERTEX=COMMON+
        "attribute vec3 aPos; attribute vec4 aData;attribute vec2 aCorner;varying mediump vec3 vColor;varying mediump float vAlpha,vHeat;varying mediump vec2 vUV;"+
        "void main(){float layer=aData.y;vec3 p=orient(aPos,layer,aData.z);vec2 xy=screen(p);"+
        "float pulse=pow(shimmer(p,aData.z),4.0);"+
        "float halfSize=aData.w*uPointScale*(0.82+0.5*pulse+0.4*uDrive)*uPixel*0.5;"+
        "if(length(p)>0.74)halfSize=min(halfSize,0.042/max(1.0,uAspect));"+
        "xy+=aCorner*halfSize;gl_Position=vec4(xy*vec2(1.0,uAspect),0.0,1.0);"+
        "vAlpha=brightness(p,aData.x,aData.z,layer);vColor=tint(aData.x*0.65+pulse*0.42,layer);vUV=aCorner;vHeat=pulse*aData.x;}";
    private static final String POINT_FRAGMENT=
        "precision mediump float; varying vec3 vColor; varying float vAlpha,vHeat;varying vec2 vUV;"+
        "void main(){float d=length(vUV);"+
        "float halo=exp(-d*d*4.3)*0.46;float core=exp(-d*d*17.0)*0.81;"+
        "float pin=exp(-d*d*86.0)*0.28;float glint=exp(-abs(vUV.x)*36.0-abs(vUV.y)*8.0)+exp(-abs(vUV.y)*36.0-abs(vUV.x)*8.0);"+
        "gl_FragColor=vec4(vColor,vAlpha*(halo+core+pin+glint*vHeat*0.18)*(1.0-smoothstep(0.82,1.0,d)));}";
    private static final String COMPOSITE_VERTEX=
        "attribute vec2 aCorner;uniform vec2 uFit,uUVScale;varying highp vec2 vUV;"+
        "void main(){gl_Position=vec4(aCorner*uFit,0.0,1.0);vUV=0.5+0.5*aCorner*uUVScale;}";
    private static final String COMPOSITE_FRAGMENT=
        "precision highp float;uniform sampler2D uFrame;uniform vec2 uSampleRadius;varying highp vec2 vUV;"+
        "void main(){vec2 d=uSampleRadius;vec3 color=texture2D(uFrame,vUV+vec2(-d.x,-d.y)).rgb+texture2D(uFrame,vUV+vec2(d.x,-d.y)).rgb+texture2D(uFrame,vUV+vec2(-d.x,d.y)).rgb+texture2D(uFrame,vUV+vec2(d.x,d.y)).rgb;gl_FragColor=vec4(color*0.25,1.0);}";

    private static final class Geometry {
        final ArrayList<Float> ribbons=new ArrayList<>(600000);
        final ArrayList<Float> points=new ArrayList<>(50000);
        final Random rng=new Random(703214);
        static final float PI=(float)Math.PI,TAU=PI*2;
        float random(){return rng.nextFloat();}
        float range(float a,float b){return a+(b-a)*random();}
        static float[] shell(float lon,float lat,float radius){
            float q=(float)Math.cos(lat);
            return new float[]{radius*q*(float)Math.cos(lon),radius*(float)Math.sin(lat),radius*q*(float)Math.sin(lon)};
        }
        static float[] mix(float[] a,float[] b,float t){
            return new float[]{a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t,a[2]+(b[2]-a[2])*t};
        }
        void point(float[] p,float strength,float layer,float seed,float size){
            pointVertex(p,strength,layer,seed,size,-1,-1);pointVertex(p,strength,layer,seed,size,1,-1);pointVertex(p,strength,layer,seed,size,1,1);
            pointVertex(p,strength,layer,seed,size,-1,-1);pointVertex(p,strength,layer,seed,size,1,1);pointVertex(p,strength,layer,seed,size,-1,1);
        }
        void pointVertex(float[] p,float strength,float layer,float seed,float size,float x,float y){
            for(float q:p)points.add(q);points.add(strength);points.add(layer);points.add(seed);points.add(size);points.add(x);points.add(y);
        }
        void rv(float[] p,float[] q,float strength,float layer,float seed,float width,float side,float end){
            for(float v:p)ribbons.add(v);for(float v:q)ribbons.add(v);
            ribbons.add(strength);ribbons.add(layer);ribbons.add(seed);ribbons.add(width);ribbons.add(side);ribbons.add(end);
        }
        void segment(float[] a,float[] b,float s,float layer,float seed,float width){
            rv(a,b,s,layer,seed,width,-1,0);rv(a,b,s,layer,seed,width,1,0);rv(a,b,s,layer,seed,width,1,1);
            rv(a,b,s,layer,seed,width,-1,0);rv(a,b,s,layer,seed,width,1,1);rv(a,b,s,layer,seed,width,-1,1);
            if(random()<.18f)point(a,s*0.86f,layer,seed,range(5,13));
        }
        // Orthogonal tracks and conductive pads on a gently faceted shell.
        void circuit(float lon,float lat,float radius,float strength,float layer,int length){
            float seed=range(0,30),dir=random()<.5f?-1:1;
            float[] a=shell(lon,lat,radius);
            for(int j=0;j<length;j++){
                if(j%2==0)lon+=dir*range(.028f,.12f);
                else lat=Math.max(-1.35f,Math.min(1.35f,lat+range(-.16f,.16f)));
                float[] b=shell(lon,lat,radius);
                float width=random()<.25f?range(7.5f,11.5f):range(4.5f,7.2f);
                segment(a,b,strength*range(.62f,1f),layer,seed,width);
                a=b;
                if(random()<.17f)point(b,strength,layer,seed,range(5,13));
            }
        }
        static float[] ring(float a,float r,float tilt,float yaw,float offset){
            float x=(float)Math.cos(a)*r,z=(float)Math.sin(a)*r;
            float ct=(float)Math.cos(tilt),st=(float)Math.sin(tilt),cy=(float)Math.cos(yaw),sy=(float)Math.sin(yaw);
            float yy=z*st+offset*ct,zz=z*ct-offset*st;
            return new float[]{x*cy+zz*sy,yy,-x*sy+zz*cy};
        }
        void arc(float rad,float tilt,float yaw,float off,float start,float length,float layer,float s,float width,int n){
            float seed=range(0,30);float[] prev=ring(start,rad,tilt,yaw,off);
            for(int i=1;i<=n;i++){
                float[] next=ring(start+length*i/n,rad,tilt,yaw,off);
                // Break the large arc into irregular data packets. A rotating
                // cluster must never look like one drawn continuous circle.
                float gate=(float)(Math.sin(i*.66+seed)+.48*Math.sin(i*.23+seed*.8));
                if(gate>-.82f&&random()>.045f)
                    segment(prev,next,s*range(.66f,1f),layer,seed,width*range(.78f,1.15f));
                prev=next;
            }
        }
        // Thick rotating data ring: bands made from short individually lit
        // strips, crenellated tracks and bars that extend radially with speech.
        void platter(float radius,float tilt,float yaw,float offset,float start,float len,float layer,int divisions){
            float step=len/divisions,res=range(.012f,.026f);
            for(int i=0;i<divisions;i++){
                float a=start+i*step;
                float field=.55f+.45f*(float)Math.sin(i*.72f+tilt*7f);
                float gap=(float)(Math.sin(i*.21+tilt*7f)+.55*Math.sin(i*.47+yaw*2f));
                if(gap<-.63f||random()<.075f+.12f*(1-field))continue;
                float r=radius+range(-.021f,.02f)+(float)Math.sin(i*.31+tilt)*.013f;
                float seed=range(0,30),strength=range(.35f,.72f);
                float a0=a+step*range(.015f,.075f),a1=a+step*range(.76f,.99f);
                // Solid-looking luminous blocks, not continuous thin wire.
                segment(ring(a0,r,tilt,yaw,offset),ring(a1,r,tilt,yaw,offset),strength,layer,seed,range(10f,16f));
                if(random()<.12f){
                    float rr=r-res*1.7f;
                    segment(ring(a0,rr,tilt,yaw,offset),ring(a1,rr,tilt,yaw,offset),strength*.64f,layer,seed,range(6.5f,10f));
                    segment(ring(a0,r,tilt,yaw,offset),ring(a0,rr,tilt,yaw,offset),strength*.68f,layer,seed,range(6f,10f));
                }
                // During speech these little banks look like a curved equalizer.
                if(random()<.24f){
                    float rr=r+range(.026f,.061f)*(.45f+field);
                    segment(ring(a,r,tilt,yaw,offset),ring(a,rr,tilt,yaw,offset),strength*.72f,layer,seed,range(5.5f,9f));
                    if(random()<.24f)point(ring(a,rr,tilt,yaw,offset),strength,layer,seed,range(7,15));
                }
                if(random()<.27f)point(ring((a0+a1)*.5f,r,tilt,yaw,offset),strength*.65f,layer,seed,range(12,27));
            }
        }
        // Uneven clusters of data cells placed on local shell patches. Short
        // glowing traces stack like fragments of a circuit board, with missing
        // rows and changing heights. None is a full ring.
        void dataPatch(float lon,float lat,float radius,float layer,int rows,int cols){
            float seed=range(0,30),sx=range(.042f,.081f),sy=range(.040f,.075f);
            for(int y=0;y<rows;y++){
                if(random()<.12f)continue;
                float la=lat+(y-rows*.5f)*sy;
                if(Math.abs(la)>1.44f)continue;
                int skip=rng.nextInt(Math.max(1,cols/2));
                int end=cols-rng.nextInt(Math.max(1,cols/3));
                for(int x=skip;x<end;x++){
                    if(random()<.18f)continue;
                    float a=lon+(x-cols*.5f)*sx+range(-.012f,.012f);
                    float r=radius+range(-.015f,.024f);
                    float heat=range(.3f,.93f);
                    float[] u=shell(a,la,r),v=shell(a+sx*range(.48f,.94f),la,r);
                    segment(u,v,heat,layer,seed,range(6.6f,11.1f));
                    if(random()<.19f)segment(v,shell(a+sx*.92f,la+sy*.57f,r),heat*.59f,layer,seed,range(5,8.0f));
                    if(random()<.16f)point(u,heat*.72f,layer,seed,range(6.5f,14));
                }
            }
        }
        Geometry(){
            // The outer shell is intentionally incomplete and denser around
            // the swept bands. Empty sectors and recessed layers create depth.
            for(int i=0;i<34;i++){
                float lon=range(0,TAU),lat=(float)Math.asin(range(-.97f,.97f));
                float area=(float)(.42+.5*Math.sin(lon*2.7+lat*3.6));
                if(random()>Math.max(.22f,area))continue;
                circuit(lon,lat,range(.86f,1.0f),range(.25f,.76f),0,2+rng.nextInt(2));
            }
            for(int i=0;i<10;i++){
                float lon=range(0,TAU),lat=range(-1.28f,1.28f);
                dataPatch(lon,lat,range(.86f,1.002f),i%5==0?3:0,2+rng.nextInt(3),3+rng.nextInt(4));
            }
            // Large plated arcs are the visual anchor, tilted as an orrery.
            platter(1.00f,.62f,.30f,.015f,-.5f,TAU*.86f,0,34);
            platter(.95f,1.18f,1.32f,-.012f,.85f,TAU*.74f,0,27);
            platter(.91f,1.43f,-.42f,-.05f,-.75f,TAU*.58f,3,20);
            // Additional fragmented, luminous boundary tracks on the outer
            // disk, kept uneven to retain the cinematic asymmetric silhouette.
            arc(.99f,.61f,.30f,.014f,-.6f,TAU*.43f,0,.85f,18f,46);
            arc(.96f,.61f,.30f,.014f,2.4f,TAU*.30f,0,.70f,14f,36);
            arc(.93f,1.18f,1.32f,-.012f,.75f,TAU*.40f,0,.76f,13f,40);
            // Bronze outer ribs and parallel segmented boundaries.
            for(int i=0;i<2;i++){
                float tilt=range(.18f,2.7f),yaw=range(0,TAU),r=range(.85f,1.03f),a=range(0,TAU);
                arc(r,tilt,yaw,range(-.025f,.025f),a,range(.25f,1.42f),0,range(.18f,.50f),range(6.5f,10.8f),10+rng.nextInt(16));
            }
            for(int i=0;i<8;i++){
                float lo=range(0,TAU),la=range(-1.27f,1.27f),r=range(.88f,1.0f),seed=range(0,30);
                segment(shell(lo,la,r),shell(lo,la,r-range(.06f,.20f)),range(.16f,.44f),0,seed,range(5.5f,8.0f));
            }

            // Smaller suspended computing shell, broad amber gyroscopic arcs,
            // clearly separated from the exterior by a darker radial gap.
            platter(.63f,.73f,1.2f,.0f,.3f,TAU*.76f,1,21);
            platter(.55f,1.26f,-.22f,.01f,-.65f,TAU*.66f,1,18);
            arc(.67f,.55f,-.65f,0,-.8f,TAU*.70f,1,.85f,21f,41);
            arc(.59f,1.22f,.2f,0,.4f,TAU*.62f,1,.94f,19f,34);
            for(int i=0;i<8;i++)circuit(range(0,TAU),range(-1.2f,1.2f),range(.34f,.65f),
                    range(.17f,.49f),1,2+rng.nextInt(3));
            for(int i=0;i<2;i++)arc(range(.25f,.53f),range(.0f,2.8f),range(0,TAU),0,range(0,TAU),range(.45f,2.0f),
                    1,range(.24f,.56f),range(5.5f,8.0f),24);

            for(int i=0;i<2;i++)dataPatch(range(0,TAU),range(-1.15f,1.15f),range(.35f,.60f),1,3+rng.nextInt(3),4+rng.nextInt(5));
            // Bright central processor. Separate nested moving rings and
            // small data chips, not a featureless white disc.
            platter(.24f,.48f,.25f,0,0,TAU*.94f,2,14);
            platter(.18f,1.16f,-.38f,0,-.5f,TAU*.85f,2,11);
            arc(.28f,.65f,1.0f,0,.2f,4.5f,2,.92f,14.5f,32);
            arc(.16f,.35f,-.75f,0,.3f,5.1f,2,.98f,13.4f,27);
            for(int i=0;i<38;i++){
                float[] p=shell(range(0,TAU),range(-1.4f,1.4f),range(.05f,.24f));
                point(p,range(.34f,.83f),2,range(0,30),range(4,13));
            }
            for(int i=0;i<15;i++)point(shell(range(0,TAU),range(-1,1),range(.015f,.075f)),
                    range(.48f,.80f),2,range(0,30),range(38,70));
            for(int i=0;i<165;i++){
                float[] p=shell(range(0,TAU),range(-1.35f,1.35f),range(.84f,1.04f));
                point(p,range(.16f,.66f),0,range(0,30),range(2.5f,9));
            }
        }
        static FloatBuffer buffer(ArrayList<Float> a){
            FloatBuffer out=ByteBuffer.allocateDirect(a.size()*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            for(float f:a)out.put(f);
            out.flip();return out;
        }
    }

    private final class SphereRenderer implements Renderer {
        static final int FRAME_W=2160,FRAME_H=3840;
        int ribbonProgram,pointProgram,ribbonVbo,pointVbo,ribbonCount,pointCount,w,h;
        int frameBuffer,frameTexture,compositeProgram,compositeVbo;
        boolean fourK;
        int drawW,drawH;
        long prev,reportStart; int frames;
        float phase=0,drive=0,t=0;
        final HologramRotation rotation=new HologramRotation();
        @Override public void onSurfaceCreated(GL10 unused,EGLConfig config){
            GLES20.glClearColor(0,0,0,1);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE);
            ribbonProgram=program(RIBBON_VERTEX,RIBBON_FRAGMENT);
            pointProgram=program(POINT_VERTEX,POINT_FRAGMENT);
            Geometry g=new Geometry();
            ribbonCount=g.ribbons.size()/12;pointCount=g.points.size()/9;
            int[] buffers=new int[2];GLES20.glGenBuffers(2,buffers,0);
            ribbonVbo=buffers[0];pointVbo=buffers[1];
            upload(ribbonVbo,Geometry.buffer(g.ribbons));
            upload(pointVbo,Geometry.buffer(g.points));
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
            setup4K();
            prev=reportStart=SystemClock.uptimeMillis();frames=0;
        }
        @Override public void onSurfaceChanged(GL10 unused,int width,int height){
            w=width;h=height;GLES20.glViewport(0,0,width,height);
        }
        @Override public void onDrawFrame(GL10 unused){
            if(w<=0||h<=0)return;
            long now=SystemClock.uptimeMillis();float dt=Math.min(.10f,Math.max(0,(now-prev)*.001f));prev=now;t+=dt;
            String m=mode;
            float base=m.equals("SPEAK")?.34f:m.equals("LISTEN")?.22f:0f;
            float target=Math.max(base,level*(m.equals("IDLE")?.25f:1f));
            drive+=(target-drive)*(1f-(float)Math.exp(-dt*11f));
            phase+=dt*(1.0f+drive*1.65f);rotation.step(dt);
            drawW=fourK?FRAME_W:w;drawH=fourK?FRAME_H:h;
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fourK?frameBuffer:0);
            GLES20.glViewport(0,0,drawW,drawH);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            float aspect=(float)drawW/drawH,scale=.89f/Math.max(1f,aspect);
            draw(ribbonProgram,ribbonVbo,ribbonCount,true,aspect,scale);
            draw(pointProgram,pointVbo,pointCount,false,aspect,scale);
            if(fourK)present4K();
            frames++;
            if(now-reportStart>=3000){
                android.util.Log.i("HenryRender",String.format(java.util.Locale.US,"HENRY_GPU_FPS=%.1f frames=%d",(frames*1000f)/(now-reportStart),frames));
                frames=0;reportStart=now;
            }
        }
        void setup4K(){
            // Every frame is independently rendered into a real UHD RGBA
            // framebuffer, regardless of the phone's physical screen size.
            int[] limit={0}; GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE,limit,0);
            fourK=false;
            if(limit[0]>=FRAME_H){
                int[] ids=new int[1];
                GLES20.glGenTextures(1,ids,0);frameTexture=ids[0];
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,frameTexture);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,FRAME_W,FRAME_H,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);
                GLES20.glGenFramebuffers(1,ids,0);frameBuffer=ids[0];
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,frameBuffer);
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,frameTexture,0);
                fourK=GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)==GLES20.GL_FRAMEBUFFER_COMPLETE
                        && GLES20.glGetError()==GLES20.GL_NO_ERROR;
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,0);
                if(fourK){
                    compositeProgram=program(COMPOSITE_VERTEX,COMPOSITE_FRAGMENT);
                    GLES20.glGenBuffers(1,ids,0);compositeVbo=ids[0];
                    FloatBuffer quad=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
                    quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).flip();
                    upload(compositeVbo,quad);GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
                }else{
                    GLES20.glDeleteFramebuffers(1,new int[]{frameBuffer},0);
                    GLES20.glDeleteTextures(1,new int[]{frameTexture},0);
                }
            }
            android.util.Log.i("HenryRender","HENRY_INTERNAL_FRAMEBUFFER="+(fourK?"2160x3840":"native_fallback")+" max_texture="+limit[0]);
        }
        void present4K(){
            // Crop only empty top/bottom space, never the hologram. Present
            // the square centre in the largest inscribed display square.
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
            GLES20.glViewport(0,0,w,h);
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glUseProgram(compositeProgram);
            float side=Math.min(w,h);
            GLES20.glUniform2f(GLES20.glGetUniformLocation(compositeProgram,"uFit"),side/w,side/h);
            GLES20.glUniform2f(GLES20.glGetUniformLocation(compositeProgram,"uUVScale"),1f,(float)FRAME_W/FRAME_H);
            float filter=Math.max(0f,(FRAME_W/side-1f)*.28f);
            GLES20.glUniform2f(GLES20.glGetUniformLocation(compositeProgram,"uSampleRadius"),filter/FRAME_W,filter/FRAME_H);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,frameTexture);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(compositeProgram,"uFrame"),0);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,compositeVbo);
            attrib(compositeProgram,"aCorner",2,8,0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
            disable(compositeProgram,"aCorner");
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,0);
        }
        void upload(int vbo,FloatBuffer b){
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER,b.remaining()*4,b,GLES20.GL_STATIC_DRAW);
        }
        void attrib(int prog,String name,int n,int stride,int offset){
            int loc=GLES20.glGetAttribLocation(prog,name);
            if(loc>=0){GLES20.glVertexAttribPointer(loc,n,GLES20.GL_FLOAT,false,stride,offset);GLES20.glEnableVertexAttribArray(loc);}
        }
        void disable(int prog,String name){int loc=GLES20.glGetAttribLocation(prog,name);if(loc>=0)GLES20.glDisableVertexAttribArray(loc);}
        void val(int prog,String name,float value){GLES20.glUniform1f(GLES20.glGetUniformLocation(prog,name),value);}
        void draw(int prog,int vbo,int count,boolean ribbon,float aspect,float scale){
            GLES20.glUseProgram(prog);
            val(prog,"uTime",t);val(prog,"uPhase",phase);val(prog,"uDrive",drive);val(prog,"uAspect",aspect);
            val(prog,"uScale",scale);val(prog,"uPixel",2f/drawW);
            val(prog,"uPointScale",Math.max(.67f,Math.min(drawW,drawH)/720f));
            val(prog,"uYaw",rotation.yaw);val(prog,"uPitch",rotation.pitch);
            val(prog,"uDetail",Math.min(1f,Math.max(0f,(Math.min(drawW,drawH)-720f)/900f)));
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            int stride=ribbon?48:36;
            attrib(prog,"aPos",3,stride,0);
            attrib(prog,"aData",4,stride,ribbon?24:12);
            if(ribbon)attrib(prog,"aEnd",3,stride,12);
            attrib(prog,"aCorner",2,stride,ribbon?40:28);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,count);
            disable(prog,"aPos");disable(prog,"aData");
            if(ribbon)disable(prog,"aEnd");
            disable(prog,"aCorner");
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,0);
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
