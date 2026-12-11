package app.netledger;

import android.app.usage.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class Usage {
    static final String[] PERIODS={"Day","Month","Year"};
    final NetworkStatsManager manager;
    final PackageManager pm;
    Usage(Context c){manager=c.getSystemService(NetworkStatsManager.class);pm=c.getPackageManager();}
    static LocalDate start(LocalDate d,int p){return p==0?d:p==1?d.withDayOfMonth(1):d.withDayOfYear(1);}
    static LocalDate move(LocalDate d,int p,int n){return p==0?d.plusDays(n):p==1?d.plusMonths(n):d.plusYears(n);}
    static String title(LocalDate d,int p){return d.format(DateTimeFormatter.ofPattern(p==0?"d MMM yyyy":p==1?"MMMM yyyy":"yyyy"));}
    static long epoch(LocalDate d){return d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    static class Row {String label;long down,up;Row(String s){label=s;}long sum(){return down+up;}}
    static class Report {
        long[] down=new long[2],up=new long[2];
        boolean[] available=new boolean[2],rankAvailable=new boolean[2];
        List<Row> apps=new ArrayList<>();
        long total(){return down[0]+up[0]+down[1]+up[1];}
    }
    Report read(LocalDate d,int p,boolean apps){
        long from=epoch(start(d,p)),end=Math.min(System.currentTimeMillis(),epoch(move(start(d,p),p,1)));
        Report r=new Report(); Map<Integer,Row> byUid=new HashMap<>();
        for(int i=0;i<2;i++){
            int network=i==0?ConnectivityManager.TYPE_MOBILE:ConnectivityManager.TYPE_WIFI;
            try{
                NetworkStats.Bucket b=manager.querySummaryForDevice(network,null,from,end);
                if(b!=null){r.down[i]=b.getRxBytes();r.up[i]=b.getTxBytes();r.available[i]=true;}
            }catch(Exception ignored){}
            if(!apps) continue;
            try(NetworkStats stats=manager.querySummary(network,null,from,end)){
                if(stats==null) continue;
                NetworkStats.Bucket b=new NetworkStats.Bucket();
                while(stats.hasNextBucket() && stats.getNextBucket(b)){
                    if(b.getRxBytes()+b.getTxBytes()==0) continue;
                    int uid=b.getUid();Row row=byUid.get(uid);
                    if(row==null){row=new Row(name(uid));byUid.put(uid,row);}
                    row.down+=b.getRxBytes();row.up+=b.getTxBytes();
                }
                r.rankAvailable[i]=true;
            }catch(Exception ignored){}
        }
        r.apps.addAll(byUid.values());r.apps.sort((a,b)->Long.compare(b.sum(),a.sum()));return r;
    }
    String name(int uid){
        String[] pkgs=pm.getPackagesForUid(uid);
        if(pkgs!=null && pkgs.length>0){
            try{return pm.getApplicationLabel(pm.getApplicationInfo(pkgs[0],0)).toString()+(pkgs.length>1?" + "+(pkgs.length-1)+" shared":"");}
            catch(Exception ignored){}
        }
        return uid==-4?"Removed apps":uid==-5?"Tethering":"System / app UID "+uid;
    }
}
