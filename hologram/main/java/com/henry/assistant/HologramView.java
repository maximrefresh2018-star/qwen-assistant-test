package com.henry.assistant;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.Random;

/** Original procedural geometry, no movie assets. All curves rotate in perspective. */
public final class HologramView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] arcLines=new float[4*160];
    private final float[][] particleBatches=new float[12][1960];
    private final int[] batchSizes=new int[12];
    private final float[] linkLines=new float[4*980];
    private final float[] tickMinor=new float[4*120], tickMajor=new float[4*24];
    private final float[] waveLines=new float[4*48];
    private final RectF bitmapDest=new RectF();
    private final Paint bitmapPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private Bitmap background,coreGlow,smallGlow;
    private int bgWidth,bgHeight;
    private final float[][] stars = new float[980][5];
    private final float[][] projected = new float[980][3];
    private final float[] wave = new float[48];
    private final long start = SystemClock.uptimeMillis();
    private String mode="BOOT", status="ИНИЦИАЛИЗАЦИЯ", subtitle="Подготовка локального распознавания речи";
    private float level=0f, smoothed=0f, phase=0f;
    private long lastFrame=start;
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Typeface light=Typeface.create("sans-serif-light",Typeface.NORMAL);
    private final float[] orbitalProjection=new float[3];
    private static final int GOLD=Color.rgb(255,169,61), HOT=Color.rgb(255,221,153);
    public HologramView(Context c) {
        super(c);setBackgroundColor(Color.rgb(4,7,10));setContentDescription("Голографический интерфейс Генри");
        Random r=new Random(49218);
        for(int i=0;i<stars.length;i++){
            double a=2*Math.PI*r.nextDouble(), u=2*r.nextDouble()-1, q=Math.sqrt(1-u*u);
            float shell=i<690 ? .91f+r.nextFloat()*.09f : .28f+r.nextFloat()*.61f;
            stars[i][0]=(float)(Math.cos(a)*q*shell);stars[i][1]=(float)(u*shell);stars[i][2]=(float)(Math.sin(a)*q*shell);
            stars[i][3]=.55f+r.nextFloat()*1.7f;stars[i][4]=r.nextFloat()*6.28f;
        }
    }
    void state(String mode,String title,String body) {
        this.mode=mode;status=title;subtitle=body;setContentDescription("Генри. "+title+". "+body);invalidate();
    }
    void level(float v){level=Math.min(1f,Math.max(0f,v));}
    String mode(){return mode;}
    private void color(int c,int a){p.setShader(null);p.setColor(c);p.setAlpha(Math.max(0,Math.min(255,a)));p.setStyle(Paint.Style.FILL);}
    private void line(Canvas c,float x,float y,float x2,float y2,int a,float width){
        color(GOLD,a);p.setStrokeWidth(width);c.drawLine(x,y,x2,y2,p);
    }
    private void text(Canvas c,String s,float x,float y,float size,int alpha,boolean bold,Paint.Align align) {
        color(HOT,alpha);p.setTextSize(size);p.setTypeface(bold?medium:light);p.setTextAlign(align);c.drawText(s,x,y,p);
    }
    private void fitText(Canvas c,String s,float cx,float y,float size,float maxWidth,int alpha,boolean bold) {
        p.setTextSize(size);p.setTypeface(bold?medium:light);
        if(p.measureText(s)>maxWidth)size*=maxWidth/p.measureText(s);
        text(c,s,cx,y,size,alpha,bold,Paint.Align.CENTER);
    }
    private void glow(Canvas c,float x,float y,float radius,int center,int edge) {
        p.setStyle(Paint.Style.FILL);p.setAlpha(255);p.setShader(new RadialGradient(x,y,Math.max(radius,1),new int[]{center,edge,0},new float[]{0f,.45f,1f},Shader.TileMode.CLAMP));c.drawCircle(x,y,radius,p);p.setShader(null);
    }
    private void project(float x,float y,float z,float ca,float sa,float cb,float sb,float[] out,float cx,float cy,float radius){
        float xx=x*ca+z*sa, zz=-x*sa+z*ca, yy=y*cb-zz*sb;zz=y*sb+zz*cb;
        float f=3.5f/(3.5f-zz);
        out[0]=cx+xx*f*radius;out[1]=cy+yy*f*radius;out[2]=zz;
    }
    private Bitmap radialTexture(int center,int edge){
        Bitmap b=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);Paint q=new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setShader(new RadialGradient(128,128,127,new int[]{center,edge,0},new float[]{0f,.45f,1f},Shader.TileMode.CLAMP));
        c.drawCircle(128,128,127,q);return b;
    }
    private void textureGlow(Canvas c,Bitmap b,float x,float y,float r){
        bitmapDest.set(x-r,y-r,x+r,y+r);c.drawBitmap(b,null,bitmapDest,bitmapPaint);
    }
    private void orbital(Canvas c,float cx,float cy,float r,float a,float b,float tilt,float rr,float beg,float end,int alpha,float sw){
        float[] q=orbitalProjection;float ca=(float)Math.cos(a),sa=(float)Math.sin(a),cb=(float)Math.cos(b),sb=(float)Math.sin(b),ct=(float)Math.cos(tilt),st=(float)Math.sin(tilt);
        int n=Math.min(160,Math.max(12,(int)((end-beg)*13))), count=0;float px=0,py=0;
        for(int i=0;i<=n;i++){float t=beg+(end-beg)*i/n;float xx=rr*(float)Math.cos(t), zz=rr*(float)Math.sin(t);
            project(xx,zz*st,zz*ct,ca,sa,cb,sb,q,cx,cy,r);
            if(i>0){arcLines[count++]=px;arcLines[count++]=py;arcLines[count++]=q[0];arcLines[count++]=q[1];}
            px=q[0];py=q[1];
        }
        color(GOLD,alpha);p.setStrokeWidth(sw);c.drawLines(arcLines,0,count,p);
    }
    private void ensureBackground(float w,float h,float k,float cx,float cy,float rad){
        if(background!=null&&bgWidth==(int)w&&bgHeight==(int)h)return;
        if(background!=null)background.recycle();
        bgWidth=(int)w;bgHeight=(int)h;
        float scale=Math.min(1f,720f/w);
        background=Bitmap.createBitmap(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(background);c.scale(scale,scale);
        c.drawColor(Color.rgb(4,7,10));glow(c,cx,cy,rad*2.0f,0x263D1908,0x132A1104);
        for(float x=18*k;x<w;x+=26*k)line(c,x,98*k,x,h-106*k,15,.55f*k);
        for(float y=99*k;y<h-99*k;y+=26*k)line(c,18*k,y,w-18*k,y,15,.55f*k);
        float m=20*k, top=30*k;
        line(c,m,top,m+39*k,top,160,1.3f*k);line(c,m,top,m,top+21*k,160,1.3f*k);
        line(c,w-m-39*k,top,w-m,top,160,1.3f*k);line(c,w-m,top,w-m,top+21*k,160,1.3f*k);
        text(c,"Г Е Н Р И",m+5*k,top+31*k,19*k,235,true,Paint.Align.LEFT);
        text(c,"01  /  LOCAL",w-m,top+21*k,10*k,150,false,Paint.Align.RIGHT);
        text(c,"ГОЛОСОВОЙ ИНТЕРФЕЙС",m+5*k,top+49*k,9*k,145,false,Paint.Align.LEFT);
        line(c,m,top+62*k,w-m,top+62*k,60,.75f*k);
        color(GOLD,210);c.drawCircle(w-m-3*k,top+48*k,2.4f*k,p);
        glow(c,cx,cy,rad*1.28f,0x32FF7800,0x11FF7800);
        for(int i=0;i<4;i++){float r=rad*(1.12f+i*.105f);color(GOLD,34-i*4);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.65f*k);c.drawCircle(cx,cy,r,p);}
        p.setStyle(Paint.Style.FILL);
        if(coreGlow==null)coreGlow=radialTexture(0x9EFFAA25,0x35FF6800);
        if(smallGlow==null)smallGlow=radialTexture(0xFFFFDEA0,0x77FF9200);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);float w=getWidth(),h=getHeight();if(w<1||h<1)return;
        long now=SystemClock.uptimeMillis();float dt=Math.min(.05f,Math.max(0f,(now-lastFrame)*.001f));lastFrame=now;
        float k=Math.min(w/420f,h/780f), t=(now-start)*.001f;
        float drive=level;
        if(mode.equals("SPEAK"))drive=Math.max(drive,.16f);
        float ease=1f-(float)Math.exp(-dt*9f);smoothed+=(drive-smoothed)*ease;phase+=dt*(1.08f+smoothed*2.1f);
        float cx=w*.5f,cy=h*.455f,rad=Math.min(w*.345f,h*.225f);
        ensureBackground(w,h,k,cx,cy,rad);
        bitmapDest.set(0,0,w,h);c.drawBitmap(background,null,bitmapDest,bitmapPaint);
        float m=20*k;
        int nMinor=0,nMajor=0;
        for(int i=0;i<144;i++){double a=i*Math.PI/72+phase*.025;float s=rad*1.42f, e=s+(i%6==0?7:2.7f)*k;
            float ax=(float)Math.cos(a),ay=(float)Math.sin(a);float[] dst=i%6==0?tickMajor:tickMinor;
            int n=i%6==0?nMajor:nMinor;dst[n++]=cx+ax*s;dst[n++]=cy+ay*s;dst[n++]=cx+ax*e;dst[n++]=cy+ay*e;
            if(i%6==0)nMajor=n;else nMinor=n;
        }
        color(GOLD,42);p.setStrokeWidth(.65f*k);c.drawLines(tickMinor,0,nMinor,p);
        color(GOLD,120);p.setStrokeWidth(1.1f*k);c.drawLines(tickMajor,0,nMajor,p);
        for(int i=0;i<7;i++){float r=rad*(1.17f+i*.038f);color(GOLD,145-i*13);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth((i==0?2.0f:.8f)*k);float st=(i*67f+t*(i%2==0?5:-4))%360;c.drawArc(cx-r,cy-r,cx+r,cy+r,st,34+i*3,false,p);}
        p.setStyle(Paint.Style.FILL);
        float a=t*.22f,b=.37f+.16f*(float)Math.sin(t*.19f),rr=rad*(1f+smoothed*.035f);
        // geodesic-looking mesh: sparse fragmented meridians, data tracks
        for(int i=0;i<12;i++){
            float tilt=(float)(i*Math.PI/12);
            orbital(c,cx,cy,rr,a,b,tilt,.98f,i*.33f,i*.33f+2.6f,33, .85f*k);
            orbital(c,cx,cy,rr,a+.2f,b,tilt,1.02f,i*.64f,i*.64f+.37f,118,(.8f+smoothed*.5f)*k);
        }
        float ca=(float)Math.cos(a),sa=(float)Math.sin(a),cb=(float)Math.cos(b),sb=(float)Math.sin(b);
        for(int i=0;i<stars.length;i++){project(stars[i][0],stars[i][1],stars[i][2],ca,sa,cb,sb,projected[i],cx,cy,rr);}
        java.util.Arrays.fill(batchSizes,0);int links=0;
        for(int i=0;i<stars.length;i++){
            float[] q=projected[i];float f=(q[2]+1f)*.5f;float flick=.55f+.45f*(float)Math.sin(t*(.7f+stars[i][3]*.35f)+stars[i][4]);
            int alpha=(int)(45+f*145+flick*50+smoothed*30);
            int depth=Math.min(3,Math.max(0,alpha/64));int size=Math.min(2,(int)(stars[i][3]));
            int batch=size*4+depth,n=batchSizes[batch];float[] points=particleBatches[batch];points[n++]=q[0];points[n++]=q[1];batchSizes[batch]=n;
            if(i%5==0){float[] z=projected[(i+7)%stars.length];float dx=q[0]-z[0],dy=q[1]-z[1];
                if(dx*dx+dy*dy<rr*rr*.22f){linkLines[links++]=q[0];linkLines[links++]=q[1];linkLines[links++]=z[0];linkLines[links++]=z[1];}}
        }
        color(GOLD,65);p.setStrokeWidth(.65f*k);if(links>0)c.drawLines(linkLines,0,links,p);
        p.setStrokeCap(Paint.Cap.ROUND);
        for(int batch=0;batch<12;batch++)if(batchSizes[batch]>0){
            int d=batch%4, sz=batch/4;color(d==3?HOT:GOLD,70+d*55);p.setStrokeWidth((1.1f+sz*.9f+d*.19f)*k);
            c.drawPoints(particleBatches[batch],0,batchSizes[batch],p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        // inner nucleus, luminous independently rotating paths.
        textureGlow(c,coreGlow,cx,cy,rad*.53f);
        for(int i=0;i<9;i++){
            float r0=.22f+i*.051f;orbital(c,cx,cy,rr,-a*1.8f+i*.08f,b+.3f,(float)(i*.84),r0,phase+i*.5f,phase+i*.5f+4.0f,135+i*10,(.85f+smoothed*.9f)*k);
        }
        textureGlow(c,smallGlow,cx,cy,rad*.18f*(1+smoothed*.25f));
        color(HOT,230);c.drawCircle(cx,cy,2.6f*k,p);
        // scanning bands and callouts
        float scan=cy+(float)Math.sin(t*.5f)*rad*.78f;line(c,cx-rad*1.13f,scan,cx+rad*1.13f,scan,35,.9f*k);
        float labelY=cy-rad*1.28f;
        text(c,"CORE  /  001",m+3*k,labelY,8*k,105,false,Paint.Align.LEFT);
        text(c,"OFFLINE",w-m,labelY,9*k,165,false,Paint.Align.RIGHT);
        // state and live speech waveform
        float sy=Math.max(cy+rad*1.6f,h*.74f);
        float waveY=sy+20*k;float waveW=Math.min(w*.66f,280*k);float step=waveW/wave.length;
        color(GOLD,110);p.setStrokeWidth(.6f*k);c.drawLine(cx-waveW/2,waveY,cx+waveW/2,waveY,p);
        for(int i=0;i<wave.length;i++){
            float shape=(float)Math.sin(Math.PI*(i+.5)/wave.length);float v=(.2f+.8f*(float)Math.abs(Math.sin(i*.72f+t*4.8f)));
            float target=(1.5f+smoothed*33f*v*shape)*k;wave[i]+=(target-wave[i])*(1f-(float)Math.exp(-dt*12f));
            int j=i*4;waveLines[j]=cx-waveW/2+i*step;waveLines[j+1]=waveY-wave[i];waveLines[j+2]=waveLines[j];waveLines[j+3]=waveY+wave[i];
        }
        color(GOLD,(int)(65+smoothed*155));p.setStrokeWidth(1.25f*k);c.drawLines(waveLines,p);
        fitText(c,status,cx,sy-7*k,20*k,w-50*k,244,true);
        // two-line transcript with proper wrapping
        p.setTextSize(13*k);p.setTypeface(light);
        String[] ws=subtitle.split(" ");String l1="",l2="";
        for(String word:ws){String candidate=l1.isEmpty()?word:l1+" "+word;if(l2.isEmpty()&&p.measureText(candidate)<w-54*k)l1=candidate;else l2=l2.isEmpty()?word:l2+" "+word;}
        fitText(c,l1,cx,sy+53*k,13*k,w-44*k,180,false);
        if(!l2.isEmpty())fitText(c,l2,cx,sy+71*k,13*k,w-44*k,145,false);
        float bottom=h-29*k;line(c,m,bottom-19*k,w-m,bottom-19*k,65, .75f*k);
        text(c,"ДЕМО  /  БЕЗ ИИ",m,bottom,9*k,130,false,Paint.Align.LEFT);
        text(c,"МИКРОФОН  •  ЛОКАЛЬНО",w-m,bottom,8*k,130,false,Paint.Align.RIGHT);
        if(isShown())postInvalidateOnAnimation();
    }
}
