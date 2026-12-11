package app.netledger;

import android.os.ParcelFileDescriptor;
import android.system.*;
import java.io.*;
import static android.system.OsConstants.*;

/** Preserve datagram boundaries between Android's TUN and the native TCP/IP engine. */
final class PacketBridge implements Closeable {
    final FileDescriptor pipe=new FileDescriptor();
    final ParcelFileDescriptor engine;
    final Traffic traffic;
    final FileDescriptor tun;
    final Runnable failed;
    volatile boolean running=true;
    Thread tx,rx;
    PacketBridge(ParcelFileDescriptor vpn,Traffic traffic,Runnable failed)throws Exception{
        this.traffic=traffic;this.failed=failed;tun=vpn.getFileDescriptor();
        FileDescriptor other=new FileDescriptor();Os.socketpair(AF_UNIX,SOCK_DGRAM|SOCK_NONBLOCK,0,pipe,other);
        try{engine=ParcelFileDescriptor.dup(other);}finally{Os.close(other);}
    }
    void start(){tx=worker(tun,pipe,true);rx=worker(pipe,tun,false);}
    Thread worker(FileDescriptor from,FileDescriptor to,boolean out){
        Thread t=new Thread(()->{
            byte[] bytes=new byte[65536];
            StructPollfd read=new StructPollfd(),write=new StructPollfd();read.fd=from;read.events=(short)POLLIN;write.fd=to;write.events=(short)POLLOUT;
            StructPollfd[] reads={read},writes={write};
            try{
                while(running){
                    if(Os.poll(reads,200)==0)continue;
                    int count;try{count=Os.read(from,bytes,0,bytes.length);}catch(ErrnoException e){if(e.errno==EAGAIN||e.errno==EINTR)continue;throw e;}
                    if(count<=0)throw new IOException();
                    while(running){
                        try{if(Os.write(to,bytes,0,count)!=count)throw new IOException();traffic.packet(bytes,count,out);break;}
                        catch(ErrnoException e){if(e.errno==EAGAIN||e.errno==EINTR){Os.poll(writes,200);continue;}throw e;}
                    }
                }
            }catch(Exception e){if(running)failed.run();}
        },out?"packet-out":"packet-in");t.start();return t;
    }
    public void close(){
        running=false;
        for(Thread t:new Thread[]{tx,rx})if(t!=null)try{t.join(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        Relay.quietClose(engine);try{Os.close(pipe);}catch(ErrnoException ignored){}
    }
}
