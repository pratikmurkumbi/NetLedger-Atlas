package app.netledger;
import java.net.*;import java.io.*;import java.util.*;import java.nio.charset.StandardCharsets;import java.util.concurrent.*;
public class RelayTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Socket login(Relay r,boolean good)throws Exception{
  Socket s=new Socket("127.0.0.1",r.server.getLocalPort());s.setSoTimeout(3000);
  DataInputStream i=new DataInputStream(s.getInputStream());DataOutputStream o=new DataOutputStream(s.getOutputStream());
  o.write(new byte[]{5,1,2});check(i.readUnsignedShort()==0x502);
  byte[] p=(good?r.secret:"wrong").getBytes(StandardCharsets.UTF_8);o.write(new byte[]{1,1,'n',(byte)p.length});o.write(p);
  check(i.readUnsignedShort()==(good?256:257));return s;
 }
 static void cmd(Socket s,int op,int port)throws Exception{
  DataOutputStream o=new DataOutputStream(s.getOutputStream());o.write(new byte[]{5,(byte)op,0,1,127,0,0,1});o.writeShort(port);
  byte[] b=new byte[10];new DataInputStream(s.getInputStream()).readFully(b);check(b[1]==0);
 }
 public static void main(String[] a)throws Exception{
  List<String> events=new CopyOnWriteArrayList<>();
  try(Relay r=new Relay((p,e)->events.add(p));ServerSocket echo=new ServerSocket(0,5,InetAddress.getLoopbackAddress());DatagramSocket udp=new DatagramSocket(0,InetAddress.getLoopbackAddress())){
   try(Socket s=login(r,false)){check(s.getInputStream().read()==-1);}
   try(Socket s=login(r,true)){cmd(s,1,echo.getLocalPort());try(Socket end=echo.accept()){end.setSoTimeout(3000);s.getOutputStream().write(101);check(end.getInputStream().read()==101);end.getOutputStream().write(77);check(s.getInputStream().read()==77);}}
   try(Socket s=login(r,true)){cmd(s,5,0);DataOutputStream o=new DataOutputStream(s.getOutputStream());
    o.writeShort(1);o.writeByte(10);o.write(new byte[]{1,127,0,0,1});o.writeShort(udp.getLocalPort());o.write(32);
    udp.setSoTimeout(3000);byte[] buf=new byte[64];DatagramPacket p=new DatagramPacket(buf,64);udp.receive(p);check(buf[0]==32);buf[0]=44;udp.send(p);
    byte[] reply=new byte[11];new DataInputStream(s.getInputStream()).readFully(reply);check(reply[10]==44 && reply[2]==10);}
   check(events.equals(Arrays.asList("TCP","UDP")));
  }
  System.out.println("PASS: rejected bad credentials, TCP round trip, UDP round trip, destination events and shutdown.");
 }
}
