package app.netledger;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

public class Home extends Activity {
    final int ink=0xff20232c, muted=0xff545d6c, paper=0xfffafbfe, lime=0xffceecfb;
    final String[] tabs={"Overview","Apps","History","Live"};
    int tab=0,period=1; volatile int version=0;
    LocalDate date=LocalDate.now();
    String selected="",selectedLabel="";
    LinearLayout root,body,nav,results,log;
    TextView liveStatus,sentStat,receivedStat,pinCount;
    Globe globe;
    int direction=0,showCount=20;
    ScrollView scroll;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler handler=new Handler(Looper.getMainLooper());
    String lastLive="";
    boolean resumed;
    final Runnable refreshLive=new Runnable(){public void run(){
        if(tab==3 && resumed){updateLive();handler.postDelayed(this,1500);}
    }};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){tab=state.getInt("tab");period=state.getInt("period",1);date=LocalDate.parse(state.getString("date"));selected=state.getString("pkg","");selectedLabel=state.getString("label","");}
        if("LIVE".equals(getIntent().getAction())) tab=3;
        root=column();root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xffffffff,0xfff7fbff,0xffe2f2fa,0xfffafbff}));
        root.setOnApplyWindowInsetsListener((v,in)->{
            root.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());return in;
        });
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(0);getWindow().setNavigationBarColor(0);setContentView(root);
    }
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("tab",tab);b.putInt("period",period);b.putString("date",date.toString());b.putString("pkg",selected);b.putString("label",selectedLabel);}
    @Override public void onResume(){super.onResume();resumed=true;render();}
    @Override public void onPause(){resumed=false;handler.removeCallbacks(refreshLive);super.onPause();}
    @Override public void onDestroy(){version++;worker.shutdownNow();super.onDestroy();}
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    LinearLayout row(LinearLayout parent){LinearLayout l=new LinearLayout(this);parent.addView(l);return l;}
    GradientDrawable shape(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(color!=ink)g.setStroke(dp(1),0xffdce1e9);return g;}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    TextView text(LinearLayout parent,String s,int sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setPadding(0,dp(3),0,dp(3));parent.addView(v);return v;
    }
    void gap(LinearLayout l,int h){l.addView(new View(this),1,dp(h));}
    LinearLayout card(LinearLayout parent,int color){LinearLayout c=column();pad(c,16,13);c.setBackground(shape(color,16));parent.addView(c);gap(parent,9);return c;}
    Button button(LinearLayout l,String label,boolean on,boolean weight,Runnable action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(label);b.setTextSize(14);b.setTextColor(on?0xffffffff:ink);
        b.setBackground(shape(on?ink:0xfffafbfc,26));b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));pad(b,4,2);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(weight?0:(l.getOrientation()==LinearLayout.HORIZONTAL?dp(48):-1),-2,weight?1:0);lp.setMargins(dp(2),dp(2),dp(2),dp(2));l.addView(b,lp);b.setOnClickListener(v->action.run());return b;
    }
    boolean allowed(){AppOpsManager ops=getSystemService(AppOpsManager.class);return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())==AppOpsManager.MODE_ALLOWED;}
    void render(){
        final int token=++version;handler.removeCallbacks(refreshLive);root.removeAllViews();
        LinearLayout head=column();pad(head,20,8);root.addView(head);
        LinearLayout brand=row(head);brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.mark);brand.addView(mark,dp(20),dp(20));
        text(brand,"  NetLedger Atlas",16,ink,true);
        TextView heading=text(head,new String[]{"Data overview","App usage","Usage history","Connection globe"}[tab],32,ink,false);
        heading.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=column();pad(body,16,8);scroll.addView(body);
        nav=row(root);nav.setBackgroundColor(0xfffafbfe);pad(nav,6,6);
        for(int i=0;i<4;i++){final int n=i;button(nav,tabs[i],tab==i,true,()->{tab=n;render();});}
        if(tab==3){live();return;}
        if(!allowed()){if(tab==0)body.addView(new Globe(this,null),-1,dp(165));
            LinearLayout c=card(body,0xffffffff);text(c,"Allow usage access",21,ink,true);text(c,"Android uses this permission to share historical data totals and app rankings with NetLedger.",16,muted,false);
            button(c,"Open usage access",true,false,()->{try{startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}catch(Exception e){toast("Open Settings and search for Usage access.");}});return;
        }
        LinearLayout p=row(body);for(int i=0;i<3;i++){final int n=i;button(p,Usage.PERIODS[i],period==i,true,()->{boolean current=Usage.start(date,period).equals(Usage.start(LocalDate.now(),period));period=n;date=current?LocalDate.now():Usage.start(date,n);render();});}
        LinearLayout dates=row(body);button(dates,"‹",false,false,()->{date=Usage.move(Usage.start(date,period),period,-1);render();}).setContentDescription("Previous period");
        TextView title=text(dates,Usage.title(date,period),17,ink,true);title.setGravity(Gravity.CENTER);dates.setGravity(Gravity.CENTER_VERTICAL);title.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        Button next=button(dates,"›",false,false,()->{date=Usage.move(Usage.start(date,period),period,1);render();});next.setContentDescription("Next period");
        boolean future=!Usage.start(date,period).isBefore(Usage.start(LocalDate.now(),period));next.setEnabled(!future);next.setAlpha(future?.35f:1f);
        gap(body,8);results=column();body.addView(results);text(results,"Reading Android usage records…",16,muted,false);
        final LocalDate day=date;final int unit=period,page=tab;
        worker.execute(()->{
            if(token!=version)return;
            Usage u=new Usage(this);
            if(page==2){
                List<Usage.Report> reports=new ArrayList<>();List<LocalDate> datesList=new ArrayList<>();
                for(int i=0;i<(unit==0?7:unit==1?12:5);i++){
                    if(token!=version)return;LocalDate d=Usage.move(day,unit,-i);datesList.add(d);reports.add(u.read(d,unit,false));
                }
                runOnUiThread(()->{if(token!=version)return;results.removeAllViews();text(results,"Periods ending with "+Usage.title(day,unit),15,muted,false);
                    for(int i=0;i<reports.size();i++){Usage.Report r=reports.get(i);LinearLayout c=card(results,0xffffffff);text(c,Usage.title(datesList.get(i),unit),16,muted,true);text(c,total(r),23,ink,true);text(c,breakdown(r),14,muted,false);}
                    note();});return;
            }
            Usage.Report r=u.read(day,unit,true);
            runOnUiThread(()->{if(token!=version)return;results.removeAllViews();
                if(page==0){LinearLayout c=card(results,0xffffffff);text(c,"Total data",15,muted,true);text(c,total(r),40,ink,false);text(c,breakdown(r),15,muted,false);
                    Globe preview=new Globe(this,null);preview.setContentDescription("Open the connection globe");preview.setOnClickListener(v->{tab=3;render();});c.addView(preview,-1,dp(120));
                    text(results,"Most active apps",20,ink,true);}
                if(!r.rankAvailable[0] || !r.rankAvailable[1])text(results,"Some app records are unavailable.",15,muted,false);
                if(r.apps.isEmpty())text(results,"Android returned no app records for this period.",16,muted,false);
                int limit=page==0?Math.min(3,r.apps.size()):r.apps.size();
                for(int i=0;i<limit;i++){Usage.Row a=r.apps.get(i);LinearLayout c=card(results,0xffffffff);text(c,a.label,17,ink,true);text(c,fmt(a.sum())+"   ·   ↓ "+fmt(a.down)+"   ↑ "+fmt(a.up),15,muted,false);
                    ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgress((int)(1000.0*a.sum()/r.apps.get(0).sum()));bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff647fa4));c.addView(bar);}
                note();});
        });
    }
    void note(){text(results,"Android updates usage in batches. Older periods depend on the records your phone retains. Shared app IDs are grouped.",14,muted,false);}
    String total(Usage.Report r){return !r.available[0]&&!r.available[1]?"Unavailable":fmt(r.total())+(!r.available[0]||!r.available[1]?" (partial)":"");}
    String breakdown(Usage.Report r){return "Mobile  "+(r.available[0]?fmt(r.down[0]+r.up[0]):"unavailable")+"   ·   Wi-Fi  "+(r.available[1]?fmt(r.down[1]+r.up[1]):"unavailable");}
    static String fmt(long n){String[] u={"B","KB","MB","GB","TB"};double d=n;int i=0;while(d>=1000 && i<4){d/=1000;i++;}return String.format(Locale.getDefault(),i==0?"%.0f %s":"%.2f %s",d,u[i]);}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void live(){
        LinearLayout chart=card(body,0xffffffff);
        liveStatus=text(chart,"",17,ink,true);
        globe=new Globe(this,this::detail);chart.addView(globe,-1,dp(195));
        pinCount=text(chart,"",13,muted,false);
        LinearLayout meters=row(body);
        sentStat=meter(meters,"↑  Outgoing");receivedStat=meter(meters,"↓  Incoming");
        gap(body,6);
        button(body,selected.isEmpty()?"Choose app":selectedLabel,false,false,this::pick);
        LinearLayout controls=row(body);button(controls,"Start",true,true,this::startLive);
        button(controls,"Stop",false,true,()->{if(!Monitor.active.isEmpty())startService(new Intent(this,Monitor.class).setAction("STOP"));});
        button(controls,"Clear",false,true,()->{Monitor.traffic.clear();updateLive();});
        text(body,"Destinations",22,ink,false);
        LinearLayout filters=row(body);String[] modes={"All","Outgoing","Incoming"};for(int i=0;i<3;i++){final int d=i;button(filters,modes[i],i==direction,true,()->{direction=d;render();});}
        log=column();body.addView(log);lastLive="";refreshLive.run();
        text(body,"IP location estimates by DB-IP · December 2026. The globe uses an offline database. Tap a destination for details.",13,muted,false);
    }
    TextView meter(LinearLayout parent,String title){
        LinearLayout c=column();c.setBackground(shape(0xffffffff,14));pad(c,10,9);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),0,dp(2),0);parent.addView(c,lp);
        text(c,title,15,muted,true);return text(c,"",17,ink,false);
    }
    void detail(Traffic.Flow f){
        Geo.Place p=Geo.get(this,f.ip);globe.focus(p);
        String location=p.label+(p.region.isEmpty()?"":" · "+p.region)+(p.city.isEmpty()?"":" · "+p.city);
        String owner=p.owner.isEmpty()?"Unknown":p.owner;
        String response=f.replied?"Remote data returned":f.connected?"TCP connection established":"No remote response confirmed";
        String report=Monitor.sessionApp+"\n"+f.transport()+"   "+f.endpoint()+"\n\nEstimated location\n"+location+
            "\n\nNetwork operator\n"+owner+(p.asn.isEmpty()?"":"  (AS"+p.asn+")")+
            "\n\nOutgoing   "+fmt(f.sent)+"  ·  "+f.outPackets+" packets\nIncoming   "+fmt(f.received)+"  ·  "+f.inPackets+" packets"+
            "\n\n"+response+"\nLast observed  "+new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date(f.last))+
            "\n\nCounts are measured at the phone’s VPN interface. IP location and network ownership can describe a CDN or relay. Physical hardware and emulator status are unknown.";
        new AlertDialog.Builder(this).setTitle("Endpoint details").setMessage(report).setPositiveButton("Done",null).show();
    }
    void updateLive(){
        Traffic session=Monitor.traffic;List<Traffic.Flow> items;long out,in,tx,rx,revision;
        synchronized(session){items=session.snapshot();out=session.sent;in=session.received;tx=session.outPackets;rx=session.inPackets;revision=session.revision;}
        liveStatus.setText(Monitor.active.isEmpty()?(items.isEmpty()?Monitor.status:"Last session · "+Monitor.sessionApp):"Live · "+Monitor.sessionApp);
        sentStat.setText(fmt(out)+"\n"+tx+" packets");receivedStat.setText(fmt(in)+"\n"+rx+" packets");
        List<Globe.Pin> pins=new ArrayList<>();List<Traffic.Flow> filtered=new ArrayList<>();Set<String> points=new HashSet<>();
        StringBuilder state=new StringBuilder().append(revision).append('/').append(showCount).append('/').append(direction);
        for(Traffic.Flow f:items){
            if((direction==1 && f.outPackets==0)||(direction==2 && f.inPackets==0))continue;
            filtered.add(f);Geo.Place p=Geo.get(this,f.ip);state.append('|').append(p.label);
            if(p.located()&&points.add(p.lat+","+p.lon))pins.add(new Globe.Pin(f,p));
        }
        globe.setPins(pins);pinCount.setText(pins.isEmpty()?"No mapped public endpoints yet":pins.size()+" mapped location"+(pins.size()==1?"":"s")+" · Drag to rotate");
        String key=state.toString();if(key.equals(lastLive))return;lastLive=key;log.removeAllViews();
        if(filtered.isEmpty())text(log,items.isEmpty()?"Start a session, then open the selected app and generate traffic.":"No packets in this direction.",15,muted,false);
        int limit=Math.min(showCount,filtered.size());
        for(int i=0;i<limit;i++){
            Traffic.Flow f=filtered.get(i);Geo.Place p=Geo.get(this,f.ip);
            LinearLayout c=card(log,0xffffffff);text(c,p.label+(p.region.isEmpty()?"":"  ·  "+p.region),18,ink,true);
            text(c,f.transport()+"   "+f.endpoint(),15,muted,false);
            if(!p.owner.isEmpty())text(c,p.owner,14,muted,false);
            text(c,"↑ "+fmt(f.sent)+"   ·   ↓ "+fmt(f.received),15,ink,false);
            c.setFocusable(true);c.setOnClickListener(v->detail(f));
        }
        if(limit<filtered.size())button(log,"Show more",false,false,()->{showCount+=20;updateLive();});
    }
    void pick(){
        if(!Monitor.active.isEmpty()){toast("Stop the current session to switch apps.");return;}
        Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps=getPackageManager().queryIntentActivities(main,0);
        apps.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));List<String> pkgs=new ArrayList<>(),labels=new ArrayList<>();
        for(ResolveInfo a:apps){String pkg=a.activityInfo.packageName;if(pkg.equals(getPackageName())||pkgs.contains(pkg))continue;pkgs.add(pkg);labels.add(a.loadLabel(getPackageManager()).toString());}
        if(pkgs.isEmpty()){toast("No selectable apps in this profile.");return;}
        new AlertDialog.Builder(this).setTitle("Monitor an app").setItems(labels.toArray(new String[0]),(dialog,i)->{selected=pkgs.get(i);selectedLabel=labels.get(i);render();}).show();
    }
    void startLive(){
        if(!Monitor.active.isEmpty()){toast("A session is already running.");return;}
        if(selected.isEmpty()){pick();return;}
        try{Intent consent=VpnService.prepare(this);if(consent!=null)startActivityForResult(consent,20);else launch();}catch(Exception e){toast("Android could not open VPN consent.");}
    }
    void launch(){try{startForegroundService(new Intent(this,Monitor.class).putExtra("pkg",selected));}catch(Exception e){toast("Android could not start the session.");}}
    @Override public void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==20){if(result==RESULT_OK)launch();else toast("VPN permission was declined.");}}
}
