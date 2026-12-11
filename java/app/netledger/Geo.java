package app.netledger;

import android.content.Context;
import com.maxmind.db.Reader;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;

final class Geo {
    static class Place {
        String country="",region="",city="",owner="",asn="",label="Location unavailable";
        double lat=Double.NaN,lon=Double.NaN;
        boolean located(){return Double.isFinite(lat)&&Double.isFinite(lon);}
    }
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final LinkedHashMap<InetAddress,Place> cache=new LinkedHashMap<>(64,.75f,true);
    private static final Set<InetAddress> pending=new HashSet<>();
    private static Reader city,asn;
    static final Place loading=placeholder("Looking up location…");
    static Place placeholder(String name){Place p=new Place();p.label=name;return p;}
    static boolean privateIp(InetAddress a){
        byte[] b=a.getAddress();return a.isSiteLocalAddress()||a.isLoopbackAddress()||a.isAnyLocalAddress()||a.isLinkLocalAddress()||a.isMulticastAddress()
            ||(b.length==16&&(b[0]&254)==252)||(b.length==4&&(b[0]&255)==100&&(b[1]&192)==64);
    }
    static synchronized Place get(Context c,InetAddress a){
        Place p=cache.get(a);if(p!=null)return p;
        if(privateIp(a))return remember(a,placeholder("Local / private network"));
        if(pending.add(a)){
            Context app=c.getApplicationContext();
            io.execute(()->{Place result;
                try{if(city==null)city=open(app,"city",125263009);if(asn==null)asn=open(app,"asn",9732632);result=lookup(a,city,asn);}
                catch(Exception e){result=placeholder("Offline lookup unavailable");}
                synchronized(Geo.class){remember(a,result);pending.remove(a);}
            });
        }
        return loading;
    }
    private static Place remember(InetAddress a,Place p){
        cache.put(a,p);if(cache.size()>512)cache.remove(cache.keySet().iterator().next());return p;
    }
    static Reader open(Context c,String name,long size)throws IOException{
        File file=new File(c.getNoBackupFilesDir(),name+"-202612.mmdb");
        if(file.length()!=size){
            File temp=new File(file.getParentFile(),file.getName()+".tmp");
            try(InputStream in=new GZIPInputStream(c.getAssets().open("geo/"+name+".gz"),65536);
                OutputStream out=new BufferedOutputStream(new FileOutputStream(temp))){
                byte[] b=new byte[65536];int n;while((n=in.read(b))>=0)out.write(b,0,n);
            }
            if(temp.length()!=size||!temp.renameTo(file)){temp.delete();throw new IOException("Database initialization failed");}
        }
        return new Reader(file,Reader.FileMode.MEMORY_MAPPED);
    }
    static Object sub(Object o,String key){return o instanceof Map?((Map)o).get(key):null;}
    static String value(Object o){return o==null?"":o.toString();}
    static String name(Object o){return value(sub(sub(o,"names"),"en"));}
    static Place lookup(InetAddress a,Reader cities,Reader networks)throws IOException{
        Place p=new Place();Map m=cities.get(a,Map.class),network=networks.get(a,Map.class);
        p.country=name(sub(m,"country"));p.city=name(sub(m,"city"));Object ss=sub(m,"subdivisions");
        if(ss instanceof List && !((List)ss).isEmpty())p.region=name(((List)ss).get(0));
        Object loc=sub(m,"location"),lat=sub(loc,"latitude"),lon=sub(loc,"longitude");
        if(lat instanceof Number && lon instanceof Number){p.lat=((Number)lat).doubleValue();p.lon=((Number)lon).doubleValue();}
        p.owner=value(sub(network,"autonomous_system_organization"));p.asn=value(sub(network,"autonomous_system_number"));
        if(!p.country.isEmpty())p.label=p.country;
        return p;
    }
}
