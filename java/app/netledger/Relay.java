package app.netledger;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Authenticated loopback relay for the selected app's VPN. No payload logging. */
final class Relay implements Closeable {
    interface Listener { void seen(String protocol, InetSocketAddress peer); default void reply(String protocol, InetSocketAddress peer) {} }
    final String secret = UUID.randomUUID().toString();
    final ServerSocket server;
    final Listener listener;
    final ExecutorService workers = Executors.newCachedThreadPool();
    final Semaphore slots = new Semaphore(64);
    final Set<Closeable> open = new HashSet<>();
    boolean closed;

    Relay(Listener listener) throws IOException {
        this.listener = listener;
        server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        workers.execute(() -> {
            while (!server.isClosed()) {
                try {
                    Socket client = server.accept();
                    if (!slots.tryAcquire()) {client.close(); continue;}
                    if (!track(client)) break;
                    workers.execute(() -> {
                        try { serve(client); } catch (IOException ignored) {}
                        finally { release(client); slots.release(); }
                    });
                } catch (IOException | RejectedExecutionException e) {break;}
            }
        });
    }

    synchronized boolean track(Closeable c) {
        if (closed) {quietClose(c); return false;}
        open.add(c); return true;
    }
    static void quietClose(Closeable c) {try {c.close();} catch (IOException ignored) {}}
    synchronized void release(Closeable c) {open.remove(c); quietClose(c);}
    public synchronized void close() {
        closed = true; quietClose(server);
        for (Closeable c : open) quietClose(c);
        open.clear(); workers.shutdownNow();
    }

    static byte[] bytes(DataInputStream in, int size) throws IOException {
        byte[] result = new byte[size]; in.readFully(result); return result;
    }
    static InetSocketAddress endpoint(DataInputStream in) throws IOException {
        int type = in.readUnsignedByte();
        if (type != 1 && type != 4) throw new IOException("Expected IP");
        return new InetSocketAddress(InetAddress.getByAddress(bytes(in,type==1?4:16)),in.readUnsignedShort());
    }
    static void response(OutputStream out, int result) throws IOException {
        out.write(new byte[]{5,(byte)result,0,1,0,0,0,0,0,0});
    }

    void serve(Socket client) throws IOException {
        client.setSoTimeout(5000);
        DataInputStream in = new DataInputStream(client.getInputStream());
        DataOutputStream out = new DataOutputStream(client.getOutputStream());
        if (in.readUnsignedByte()!=5) return;
        boolean supported = false;
        for(byte method : bytes(in,in.readUnsignedByte())) if(method==2) supported=true;
        out.write(new byte[]{5,(byte)(supported?2:255)});
        if(!supported || in.readUnsignedByte()!=1) return;
        byte[] user = bytes(in,in.readUnsignedByte()), pass = bytes(in,in.readUnsignedByte());
        boolean ok = Arrays.equals(user,new byte[]{'n'}) && MessageDigest.isEqual(pass,secret.getBytes(StandardCharsets.UTF_8));
        out.write(new byte[]{1,(byte)(ok?0:1)});
        if (!ok || in.readUnsignedByte()!=5) return;
        int command = in.readUnsignedByte(); in.readUnsignedByte();
        InetSocketAddress target = endpoint(in);
        client.setSoTimeout(300000);
        if (command==5) { response(out,0); udp(client,in,out); return; }
        if (command!=1) {response(out,7); return;}
        Socket remote = new Socket();
        if(!track(remote)) return;
        try {
            try {remote.connect(target,10000);} catch(IOException e) {response(out,5); return;}
            listener.seen("TCP",target); response(out,0);
            remote.setSoTimeout(300000);
            Future<?> back = workers.submit(() -> copy(remote,client,()->listener.reply("TCP",target)));
            copy(client,remote,null);
            try {back.get(5,TimeUnit.MINUTES);} catch(Exception ignored) {back.cancel(true);}
        } finally {release(remote);}
    }

    static void copy(Socket from,Socket to,Runnable firstReply) {
        try {
            byte[] buffer = new byte[16384]; int n;
            InputStream src=from.getInputStream(); OutputStream dst=to.getOutputStream();
            while((n=src.read(buffer))!=-1){dst.write(buffer,0,n);if(firstReply!=null){firstReply.run();firstReply=null;}}
            to.shutdownOutput();
        } catch(IOException ignored) {quietClose(from); quietClose(to);}
    }

    void udp(Socket client,DataInputStream in,DataOutputStream out) throws IOException {
        DatagramSocket socket = new DatagramSocket();
        if(!track(socket)) return;
        Set<InetSocketAddress> peers = Collections.synchronizedSet(new HashSet<>());
        try {
            workers.execute(() -> {
                byte[] buffer = new byte[65535];
                try {
                    while (!socket.isClosed()) {
                        DatagramPacket p=new DatagramPacket(buffer,buffer.length); socket.receive(p);
                        if(!peers.contains(p.getSocketAddress())) continue;
                        listener.reply("UDP",(InetSocketAddress)p.getSocketAddress());
                        byte[] address=p.getAddress().getAddress();
                        out.writeShort(p.getLength()); out.writeByte(address.length+6);
                        out.writeByte(address.length==4?1:4); out.write(address);
                        out.writeShort(p.getPort()); out.write(buffer,0,p.getLength());
                    }
                } catch(IOException ignored) {quietClose(client);}
            });
            while(!client.isClosed()) {
                int size=in.readUnsignedShort(), header=in.readUnsignedByte();
                InetSocketAddress dest=endpoint(in);
                if(header!=dest.getAddress().getAddress().length+6 || size>65507) return;
                byte[] data=bytes(in,size);
                if(peers.size()>=128 && !peers.contains(dest)) return;
                if(peers.add(dest)) listener.seen("UDP",dest);
                socket.send(new DatagramPacket(data,size,dest));
            }
        } finally {release(socket);}
    }
}
