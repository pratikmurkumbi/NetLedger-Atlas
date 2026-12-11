package app.netledger;

import java.net.*;
import java.util.*;

/** Metadata of the most recent endpoints, bounded independently of traffic volume. */
final class Traffic {
    static final class Flow {
        final InetAddress ip; final int port,protocol;
        long sent,received,outPackets,inPackets,last; boolean connected,replied;
        Flow(InetAddress ip,int port,int protocol){this.ip=ip;this.port=port;this.protocol=protocol;}
        Flow(Flow f){this(f.ip,f.port,f.protocol);sent=f.sent;received=f.received;outPackets=f.outPackets;inPackets=f.inPackets;last=f.last;connected=f.connected;replied=f.replied;}
        String transport(){return protocol==6?"TCP":protocol==17?"UDP":protocol==58?"ICMPv6":protocol==1?"ICMP":"IP "+protocol;}
        String endpoint(){String s=ip.getHostAddress();return port<0?s:(ip instanceof Inet6Address?"["+s+"]":s)+":"+port;}
    }
    final LinkedHashMap<String,Flow> recent=new LinkedHashMap<>(32,.75f,true);
    long sent,received,outPackets,inPackets,revision;
    synchronized void clear(){recent.clear();sent=received=outPackets=inPackets=0;revision++;}
    private Flow get(InetAddress ip,int port,int protocol){
        String key=ip.getHostAddress()+"/"+port+"/"+protocol;
        Flow f=recent.get(key);if(f==null){f=new Flow(ip,port,protocol);recent.put(key,f);
            if(recent.size()>150)recent.remove(recent.keySet().iterator().next());}
        f.last=System.currentTimeMillis();revision++;return f;
    }
    synchronized void evidence(String proto,InetSocketAddress dest,boolean reply){
        Flow f=get(dest.getAddress(),dest.getPort(),proto.equals("TCP")?6:17);
        if(reply)f.replied=true;else if(proto.equals("TCP"))f.connected=true;
    }
    synchronized List<Flow> snapshot(){
        List<Flow> result=new ArrayList<>();for(Flow f:recent.values())result.add(new Flow(f));Collections.reverse(result);return result;
    }
    static int word(byte[] p,int i){return ((p[i]&255)<<8)|(p[i+1]&255);}
    void packet(byte[] p,int n,boolean outgoing){
        if(n<20)return;
        int v=(p[0]&255)>>4,off,proto,index,length;boolean fragment=false;
        if(v==4){
            off=(p[0]&15)*4;if(off<20||off>n)return;
            proto=p[9]&255;index=outgoing?16:12;length=4;fragment=(word(p,6)&8191)!=0;
        }else if(v==6 && n>=40){
            proto=p[6]&255;off=40;index=outgoing?24:8;length=16;
            for(int loops=0;loops<8 && (proto==0||proto==43||proto==60||proto==44||proto==51);loops++){
                if(off+8>n)return;
                int next=p[off]&255;
                if(proto==44){fragment=(word(p,off+2)&0xfff8)!=0;off+=8;}
                else{off+=proto==51?((p[off+1]&255)+2)*4:((p[off+1]&255)+1)*8;}
                proto=next;if(off>n)return;if(fragment)break;
            }
        }else return;
        int port=!fragment&&(proto==6||proto==17)&&off+4<=n?word(p,off+(outgoing?2:0)):-1;
        try{
            InetAddress ip=InetAddress.getByAddress(Arrays.copyOfRange(p,index,index+length));
            synchronized(this){Flow f=get(ip,port,proto);if(outgoing){f.sent+=n;f.outPackets++;sent+=n;outPackets++;}
                else{f.received+=n;f.inPackets++;received+=n;inPackets++;}}
        }catch(UnknownHostException ignored){}
    }
}
