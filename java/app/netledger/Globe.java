package app.netledger;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import java.io.*;
import java.util.*;

final class Globe extends View {
    interface OnPin {void open(Traffic.Flow f);}
    static class Pin{Traffic.Flow flow;Geo.Place place;float x,y;boolean visible;Pin(Traffic.Flow f,Geo.Place p){flow=f;place=p;}}
    final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    static float[] land;
    List<Pin> pins=Collections.emptyList();
    final OnPin tap;
    double lon=38,lat=18,targetLon=38,targetLat=18;
    float downX,downY,lastX,lastY;
    boolean dragged,tracking;long interacted,lastFrame;
    float[] dots;
    Globe(Context c,OnPin tap){super(c);this.tap=tap;setContentDescription("Rotating globe of estimated server locations. Destinations are also listed below.");setClickable(true);
        if(land==null)try(DataInputStream in=new DataInputStream(c.getAssets().open("land.bin"))){
            ArrayList<Float> coords=new ArrayList<>();while(true){try{
                double a=Math.toRadians(in.readShort()),b=Math.toRadians(in.readShort());coords.add((float)(Math.cos(a)*Math.cos(b)));coords.add((float)(Math.cos(a)*Math.sin(b)));coords.add((float)Math.sin(a));
            }catch(EOFException end){break;}}
            land=new float[coords.size()];for(int i=0;i<land.length;i++)land[i]=coords.get(i);
        }catch(IOException e){land=new float[0];}
        dots=new float[land.length/3*2];
    }
    void setPins(List<Pin> next){
        boolean first=pins.isEmpty()&&!next.isEmpty();pins=next;
        if(first)focus(next.get(0).place);invalidate();
    }
    void focus(Geo.Place p){if(!p.located())return;targetLon=p.lon;targetLat=p.lat;interacted=SystemClock.uptimeMillis();invalidate();}
    void paint(int color){pen.setShader(null);pen.setColor(color);pen.setStyle(Paint.Style.FILL);}
    @Override public void onDraw(Canvas c){
        float w=getWidth(),h=getHeight(),r=Math.min(w*.34f,h*.43f),x=w/2,y=h*.50f;
        long now=SystemClock.uptimeMillis();float dt=Math.min(80,now-lastFrame);lastFrame=now;
        if(!tracking && now-interacted>6500){targetLon+=dt*.0025;}
        lon+=Math.IEEEremainder(targetLon-lon,360)*.16;lat+=(targetLat-lat)*.16;
        double a=Math.toRadians(lon),b=Math.toRadians(lat),ca=Math.cos(a),sa=Math.sin(a),cb=Math.cos(b),sb=Math.sin(b);
        paint(0xffffffff);pen.setShader(new LinearGradient(0,0,0,h,new int[]{0xfffcfdff,0xfff9f9ff,0xffd9effa},null,Shader.TileMode.CLAMP));c.drawRoundRect(0,0,w,h,24,24,pen);
        paint(0xffffffff);pen.setShader(new RadialGradient(x-r*.35f,y-r*.42f,r*1.58f,new int[]{0xffffffff,0xffecfafc,0xffc8d4f1,0xffe5bbeb,0xff647896,0xffdeecff},new float[]{0,.45f,.71f,.83f,.94f,1},Shader.TileMode.CLAMP));c.drawCircle(x,y,r,pen);
        paint(0xff7a88a3);pen.setStrokeWidth(Math.max(1.5f,r*.017f));pen.setStrokeCap(Paint.Cap.ROUND);
        int count=0;
        for(int i=0;i<land.length;i+=3){double base=land[i]*ca+land[i+1]*sa,z=base*cb+land[i+2]*sb;if(z<=0)continue;
            dots[count++]=x+(float)(-land[i]*sa+land[i+1]*ca)*r;dots[count++]=y-(float)(land[i+2]*cb-base*sb)*r;}
        c.drawPoints(dots,0,count,pen);
        paint(0xffc2c9d6);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1);c.drawCircle(x,y,r,pen);
        float pulse=(now%1700)/1700f;
        for(Pin p:pins){double la=Math.toRadians(p.place.lat),lo=Math.toRadians(p.place.lon-lon),base=Math.cos(la)*Math.cos(lo);
            p.visible=base*cb+Math.sin(la)*sb>0;if(!p.visible)continue;
            p.x=x+(float)(Math.cos(la)*Math.sin(lo))*r;p.y=y-(float)(Math.sin(la)*cb-base*sb)*r;
            paint(0xff16577c);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2);pen.setAlpha((int)(160*(1-pulse)));c.drawCircle(p.x,p.y,r*(.035f+.08f*pulse),pen);
            paint(0xffffffff);c.drawCircle(p.x,p.y,r*.044f,pen);paint(0xff235570);c.drawCircle(p.x,p.y,r*.028f,pen);
        }
        if(isShown()&&getWindowVisibility()==VISIBLE && android.animation.ValueAnimator.areAnimatorsEnabled())postInvalidateDelayed(65);
    }
    @Override public boolean performClick(){super.performClick();return true;}
    @Override public boolean onTouchEvent(MotionEvent e){
        float x=e.getX(),y=e.getY();switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:downX=lastX=x;downY=lastY=y;dragged=false;tracking=true;return true;
            case MotionEvent.ACTION_MOVE:
                if(!dragged && Math.abs(x-downX)>ViewConfiguration.get(getContext()).getScaledTouchSlop()){dragged=true;getParent().requestDisallowInterceptTouchEvent(true);}
                if(dragged){targetLon-=(x-lastX)*130/getWidth();targetLat=Math.max(-85,Math.min(85,targetLat+(y-lastY)*110/getHeight()));}
                lastX=x;lastY=y;interacted=SystemClock.uptimeMillis();invalidate();return true;
            case MotionEvent.ACTION_UP:if(!dragged){performClick();Pin closest=null;double limit=26*getResources().getDisplayMetrics().density;
                for(Pin p:pins){double d=Math.hypot(p.x-x,p.y-y);if(p.visible && d<limit){limit=d;closest=p;}}
                if(closest!=null && tap!=null)tap.open(closest.flow);}
            case MotionEvent.ACTION_CANCEL:tracking=false;getParent().requestDisallowInterceptTouchEvent(false);return true;
            default:return true;
        }
    }
}
