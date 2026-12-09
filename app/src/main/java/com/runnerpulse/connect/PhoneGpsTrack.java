package com.runnerpulse.connect;

import java.util.ArrayList;
import java.util.List;

/** Pure recording math: monotonic time, no interpolation across interruptions. */
final class PhoneGpsTrack {
    static final int LIMIT = 8000;
    static final long MAX_ACTIVE_MS = 8L * 3600 * 1000;
    static final class Point {
        final double lat, lon, seconds, meters;
        final int segment;
        final Double speed, altitude, accuracy, verticalAccuracy;
        Point(double lat,double lon,double seconds,double meters,int segment,Double speed){this(lat,lon,seconds,meters,segment,speed,null,null,null);}
        Point(double lat,double lon,double seconds,double meters,int segment,Double speed,Double altitude,Double accuracy,Double verticalAccuracy){this.lat=lat;this.lon=lon;this.seconds=seconds;this.meters=meters;this.segment=segment;this.speed=speed;this.altitude=altitude;this.accuracy=accuracy;this.verticalAccuracy=verticalAccuracy;}
    }
    final boolean bike;
    final List<Point> points = new ArrayList<>();
    double meters;
    Double speed;
    int segment;
    long lastFix=-1, anchorTime=-1;
    double anchorAccuracy;
    Point anchor;
    PhoneGpsTrack(boolean bike){this.bike=bike;}
    void gap(){anchor=null;lastFix=-1;anchorTime=-1;speed=null;segment++;}
    static double distance(double a,double b,double c,double d){
        double r=Math.PI/180, x=Math.sin((c-a)*r/2),y=Math.sin((d-b)*r/2);
        double h=x*x+Math.cos(a*r)*Math.cos(c*r)*y*y;
        return 6371000*2*Math.asin(Math.sqrt(Math.max(0,Math.min(1,h))));
    }
    String add(double lat,double lon,double accuracy,long fix,long now,double seconds){return add(lat,lon,accuracy,fix,now,seconds,null,null);}
    String add(double lat,double lon,double accuracy,long fix,long now,double seconds,Double altitude,Double verticalAccuracy){
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||!Double.isFinite(accuracy)||!Double.isFinite(seconds)||Math.abs(lat)>90||Math.abs(lon)>180||accuracy<0||accuracy>25||seconds<0||fix<0||fix>now+1000||now-fix>15000)return "weak";
        if(lastFix>=0&&fix<=lastFix)return "stale";
        if(lastFix>=0&&fix-lastFix>30000)gap();
        if(points.size()>=LIMIT)return "full";
        if(anchor!=null){
            double dt=(fix-anchorTime)/1000d,d=distance(anchor.lat,anchor.lon,lat,lon);
            if(dt<=0||d/dt>(bike?32:9))return "jump";
            lastFix=fix;
            if(d<Math.max(5,(accuracy+anchorAccuracy)*.45)||dt<2){if(bike&&dt>=8)speed=null;return "still";}
            speed=d/dt;meters+=d;
        }else lastFix=fix;
        boolean goodAlt=bike&&altitude!=null&&Double.isFinite(altitude)&&altitude>=-500&&altitude<=9000&&verticalAccuracy!=null&&Double.isFinite(verticalAccuracy)&&verticalAccuracy>=0&&verticalAccuracy<=15;
        anchor=new Point(lat,lon,seconds,meters,segment,speed,goodAlt?altitude:null,bike?accuracy:null,goodAlt?verticalAccuracy:null);points.add(anchor);anchorTime=fix;anchorAccuracy=accuracy;
        return "ok";
    }
}
