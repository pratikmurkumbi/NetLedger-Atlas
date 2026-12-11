package app.netledger;

import android.app.*;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.net.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import hev.htproxy.TProxyService;

public class Monitor extends VpnService {
    static volatile String active="", status="Choose an app to start a live session.";
    static volatile Traffic traffic=new Traffic();
    static volatile String sessionApp="";
    PacketBridge bridge;
    Relay relay;
    ParcelFileDescriptor tunnel;
    File config;
    boolean started;
    final Handler timer=new Handler(Looper.getMainLooper());
    final Runnable tick=new Runnable(){public void run(){
        if(!started) return;
        if(!TProxyService.TProxyIsRunning()){status="Session ended because the network engine stopped.";finishSession();return;}

        timer.postDelayed(this,1500);
    }};
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null || "STOP".equals(intent.getAction())){
            status="Session stopped.";finishSession();return START_NOT_STICKY;
        }
        if(started) return START_NOT_STICKY;
        try{
            String pkg=intent.getStringExtra("pkg");
            ApplicationInfo info=getPackageManager().getApplicationInfo(pkg,0);
            if(pkg.equals(getPackageName())) throw new IllegalArgumentException();
            String label=info.loadLabel(getPackageManager()).toString();
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("session","Live network sessions",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,Home.class).setAction("LIVE"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,Monitor.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
            startForeground(1,new Notification.Builder(this,"session").setSmallIcon(app.netledger.R.drawable.mark)
                .setContentTitle("Monitoring "+label).setContentText("Tap to view server activity").setContentIntent(open)
                .setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build());
            Builder b=new Builder().setSession("NetLedger · "+label).setMtu(1500).setMetered(false)
                .addAddress("198.18.0.1",32).addAddress("fd68:6e65:7400::1",128)
                .addRoute("0.0.0.0",0).addRoute("::",0).addAllowedApplication(pkg);
            ConnectivityManager cm=getSystemService(ConnectivityManager.class);
            LinkProperties lp=cm.getLinkProperties(cm.getActiveNetwork());
            if(lp!=null) for(InetAddress addr:lp.getDnsServers()) b.addDnsServer(addr);
            final Traffic session=new Traffic();
            relay=new Relay(new Relay.Listener(){
                public void seen(String protocol,InetSocketAddress peer){session.evidence(protocol,peer,false);}
                public void reply(String protocol,InetSocketAddress peer){session.evidence(protocol,peer,true);}
            });
            config=new File(getCacheDir(),"live.yml");
            try(FileWriter w=new FileWriter(config)){
                w.write("tunnel:\n  mtu: 1500\nsocks5:\n  address: 127.0.0.1\n  port: "+relay.server.getLocalPort()+
                    "\n  udp: 'tcp'\n  username: 'n'\n  password: '"+relay.secret+"'\nmisc:\n  max-session-count: 64\n  log-level: error\n");
            }
            tunnel=b.establish();
            if(tunnel==null)throw new IOException();
            bridge=new PacketBridge(tunnel,session,()->timer.post(()->{if(started && traffic==session){status="Network interface closed.";finishSession();}}));
            if(!TProxyService.TProxyStartService(config.getPath(),bridge.engine.getFd()))throw new IOException();
            traffic=session;sessionApp=label;bridge.start();
            started=true; active=pkg;status="Monitoring "+label;timer.postDelayed(tick,1000);
        }catch(Exception | LinkageError e){android.util.Log.e("AtlasSession","Session setup failed",e);status="Could not start monitoring ("+e.getClass().getSimpleName()+"). Check VPN consent and try again.";finishSession();}
        return START_NOT_STICKY;
    }
    static String hint(InetSocketAddress peer){
        InetAddress address=peer.getAddress();
        boolean local=address.isSiteLocalAddress() || address.isLinkLocalAddress() || address.isLoopbackAddress()
            || (address instanceof Inet6Address && (address.getAddress()[0]&0xfe)==0xfc);
        String scope=local?"Local network":"Network endpoint";
        switch(peer.getPort()){
            case 80: return scope+" · Common HTTP port";
            case 443: return scope+" · Common HTTPS port";
            case 53: return scope+" · Common DNS port";
            default: return scope;
        }
    }
    @Override public void onRevoke(){status="Android revoked VPN access.";finishSession();}
    void finishSession(){
        releaseSession();stopSelf();
    }
    void releaseSession(){
        timer.removeCallbacksAndMessages(null);
        if(started) TProxyService.TProxyStopService();
        if(bridge!=null){bridge.close();bridge=null;}
        if(tunnel!=null) Relay.quietClose(tunnel);
        if(relay!=null) relay.close();
        if(config!=null) config.delete();
        started=false;active="";tunnel=null;relay=null;config=null;stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onDestroy(){releaseSession();super.onDestroy();}
}
