package app.netledger;
import java.io.*;import java.net.*;import com.maxmind.db.Reader;
public final class Verify {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  Traffic t=new Traffic();
  byte[] v4=new byte[40];v4[0]=69;v4[9]=6;v4[16]=8;v4[17]=8;v4[18]=8;v4[19]=8;v4[22]=1;v4[23]=(byte)187;t.packet(v4,40,true);
  System.arraycopy(v4,16,v4,12,4);v4[20]=1;v4[21]=(byte)187;t.packet(v4,40,false);
  Traffic.Flow f=t.snapshot().get(0);check(f.port==443&&f.sent==40&&f.received==40&&f.inPackets==1&&f.outPackets==1);
  byte[] v6=new byte[56];v6[0]=96;v6[6]=0;v6[40]=17;v6[8]=32;v6[9]=1;v6[48]=0;v6[49]=53;t.packet(v6,56,false);
  f=t.snapshot().get(0);check(f.ip instanceof Inet6Address&&f.port==53&&f.protocol==17&&f.received==56);
  try(Reader city=new Reader(new File(args[0]));Reader asn=new Reader(new File(args[1]))){
   for(String ip:new String[]{"8.8.8.8","157.240.1.35","2606:4700:4700::1111"}){
    Geo.Place p=Geo.lookup(InetAddress.getByName(ip),city,asn);check(p.located()&&!p.country.isEmpty()&&!p.owner.isEmpty());
    System.out.println(ip+" => "+p.country+" / "+p.region+" / "+p.city+" / "+p.owner+" AS"+p.asn);
   }
  }
  System.out.println("Verified packet direction, IPv4, IPv6 extension header, and offline database lookups.");
 }
}
