package com.runnerpulse.connect;

/** Run with javac/java: no Android runtime or synthetic production data. */
public final class PhoneGpsTrackTest {
    private static int checks;
    private static void check(boolean value){checks++;if(!value)throw new AssertionError("GPS check "+checks);}
    private static String add(PhoneGpsTrack t,double lat,long ms,double acc){return t.add(lat,7,acc,ms,ms,ms/1000d);}
    public static void main(String[] args){
        PhoneGpsTrack t=new PhoneGpsTrack(false);
        check(add(t,45,1000,4).equals("ok"));
        check(add(t,45.00018,7000,4).equals("ok"));
        check(t.meters>19&&t.meters<21);
        check(t.speed>3&&t.speed<3.5);
        check(add(t,45.00018,8000,4).equals("still"));
        check(add(t,45.00019,9000,70).equals("weak"));
        check(add(t,45.001,8000,4).equals("stale"));
        check(add(t,46,10000,4).equals("jump"));
        check(t.add(45,7,4,0,50000,5).equals("weak"));
        double before=t.meters;t.gap();
        check(add(t,45.03,20000,4).equals("ok"));
        check(t.meters==before&&t.speed==null);
        check(add(t,45.05,60000,4).equals("ok"));
        check(t.meters==before&&t.points.get(t.points.size()-1).segment==2);
        check(add(t,45.05,61000,Double.NaN).equals("weak"));
        PhoneGpsTrack r=new PhoneGpsTrack(false),b=new PhoneGpsTrack(true);
        add(r,45,1000,4);add(b,45,1000,4);
        check(add(r,45.00065,6000,4).equals("jump"));
        check(add(b,45.00065,6000,4).equals("ok"));
        check(PhoneGpsTrack.MAX_ACTIVE_MS==28800000);
        PhoneGpsTrack full=new PhoneGpsTrack(false);for(int i=0;i<PhoneGpsTrack.LIMIT;i++)full.points.add(new PhoneGpsTrack.Point(45,7,0,0,0,null));
        check(add(full,45,1000,4).equals("full"));
        PhoneGpsTrack altBike=new PhoneGpsTrack(true);
        check(altBike.add(45,7,4,1000,1000,0,120d,5d).equals("ok"));
        check(altBike.points.get(0).altitude==120d&&altBike.points.get(0).accuracy==4d&&altBike.points.get(0).verticalAccuracy==5d);
        check(altBike.add(45.0002,7,4,7000,7000,6,130d,30d).equals("ok"));
        check(altBike.points.get(1).altitude==null&&altBike.points.get(1).verticalAccuracy==null);
        check(altBike.add(45.0002,7,4,16000,16000,15,130d,5d).equals("still")&&altBike.speed==null);
        PhoneGpsTrack altRun=new PhoneGpsTrack(false);
        check(altRun.add(45,7,4,1000,1000,0,120d,5d).equals("ok")&&altRun.points.get(0).altitude==null);
        System.out.println(checks+" GPS checks passed");
    }
}
