package cn.ohmyterm.scrcpy;

import org.junit.Test;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public class ProxyTunnelTest {
    private ProxyConfig proxy(String type){ProxyConfig p=new ProxyConfig();p.enabled=true;p.type=type;return p;}
    @Test public void httpConnectAuthAndIPv6DoNotConsumeAdbBytes()throws Exception {
        ProxyConfig p=proxy("http");p.username="user";p.password="pass";
        ByteArrayInputStream in=new ByteArrayInputStream("HTTP/1.1 200 Connected\r\nX-Test: yes\r\n\r\nCNXN".getBytes(StandardCharsets.US_ASCII));ByteArrayOutputStream out=new ByteArrayOutputStream();
        ProxyTunnel.negotiate(in,out,p,"::1",5555);
        assertTrue(out.toString("UTF-8").startsWith("CONNECT [::1]:5555 HTTP/1.1\r\nHost: [::1]:5555\r\n"));assertTrue(out.toString("UTF-8").contains("Proxy-Authorization: Basic dXNlcjpwYXNz"));assertEquals('C',in.read());assertEquals(3,in.available());
    }
    @Test public void httpAcceptsAllSuccessfulConnectCodesAndRejectsAuthOrOversizedHeaders()throws Exception {
        ProxyTunnel.negotiate(new ByteArrayInputStream("HTTP/1.0 204 Connected\r\n\r\n".getBytes(StandardCharsets.US_ASCII)),new ByteArrayOutputStream(),proxy("https"),"target.example",5555);
        for(String text:new String[]{"HTTP/1.1 407 Denied\r\n\r\n","HTTP/1.1 502 Failed\r\n\r\n",new String(new char[16384]).replace('\0','x')}){
            try{ProxyTunnel.negotiate(new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII)),new ByteArrayOutputStream(),proxy("http"),"target.example",5555);fail();}catch(IOException expected){}
        }
    }
    @Test public void socksDomainIsSentToProxyAndBoundAddressIsFullyDrained()throws Exception {
        ByteArrayInputStream in=new ByteArrayInputStream(new byte[]{5,0,5,0,0,3,3,'a','b','c',0,1,'C','N','X','N'});ByteArrayOutputStream out=new ByteArrayOutputStream();
        ProxyTunnel.negotiate(in,out,proxy("socks5"),"target.example",5555);byte[] bytes=out.toByteArray();
        assertArrayEquals(new byte[]{5,1,0,5,1,0,3,14},java.util.Arrays.copyOf(bytes,8));assertTrue(new String(bytes,StandardCharsets.ISO_8859_1).contains("target.example"));assertEquals(0x15,bytes[bytes.length-2]&255);assertEquals(0xb3,bytes[bytes.length-1]&255);assertEquals('C',in.read());
    }
    @Test public void socksAuthAndIpv6WireFormat()throws Exception {
        ProxyConfig p=proxy("socks5");p.username="u";p.password="p";
        byte[] reply=new byte[4+4+16+2+1];reply[0]=5;reply[1]=2;reply[2]=1;reply[3]=0;reply[4]=5;reply[7]=4;reply[reply.length-1]='C';
        ByteArrayInputStream in=new ByteArrayInputStream(reply);ByteArrayOutputStream out=new ByteArrayOutputStream();ProxyTunnel.negotiate(in,out,p,"::1",5555);
        byte[] wire=out.toByteArray();assertArrayEquals(new byte[]{5,1,2,1,1,'u',1,'p',5,1,0,4},java.util.Arrays.copyOf(wire,12));assertEquals(1,wire[27]);assertEquals('C',in.read());
    }
    @Test public void rejectsSocksAuthMismatchDenialAndTruncation()throws Exception {
        for(byte[] reply:new byte[][]{{5,2},{5,0,5,5,0,1},{5,0,5,0,0,9},{5,0,5,0,0,4,0}}){try{ProxyTunnel.negotiate(new ByteArrayInputStream(reply),new ByteArrayOutputStream(),proxy("socks5"),"target.example",5555);fail();}catch(IOException expected){}}
    }
    @Test(timeout=5000) public void actualHttpSocketRetainsCoalescedTunnelPayload()throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            ExecutorService worker=Executors.newSingleThreadExecutor();Future<?> task=worker.submit(()->{try(Socket s=server.accept()){InputStream in=s.getInputStream();int tail=0;while(tail!=0x0d0a0d0a){int v=in.read();if(v<0)throw new EOFException();tail=(tail<<8)|v;}s.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\nCNXN".getBytes(StandardCharsets.US_ASCII));}catch(IOException e){throw new RuntimeException(e);}});
            try{Profile p=new Profile();p.host="target.example";p.proxy=proxy("http");p.proxy.host="127.0.0.1";p.proxy.port=server.getLocalPort();try(Socket s=ProxyTunnel.open(p,owned->{})){byte[] marker=new byte[4];new DataInputStream(s.getInputStream()).readFully(marker);assertEquals("CNXN",new String(marker,StandardCharsets.US_ASCII));}task.get(2,TimeUnit.SECONDS);}finally{worker.shutdownNow();}
        }
    }
    @Test(timeout=5000) public void cancellationClosesSocketDuringProxyNegotiation()throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            ExecutorService worker=Executors.newSingleThreadExecutor();AtomicReference<Socket> owned=new AtomicReference<>();
            Profile p=new Profile();p.host="target.example";p.proxy=proxy("socks5");p.proxy.host="127.0.0.1";p.proxy.port=server.getLocalPort();
            Future<?> task=worker.submit(()->{try{ProxyTunnel.open(p,owned::set);fail();}catch(IOException expected){}});
            try(Socket peer=server.accept()){assertNotNull(owned.get());owned.get().close();task.get(2,TimeUnit.SECONDS);}finally{worker.shutdownNow();}
        }
    }
    @Test(timeout=5000) public void httpsRequiresTlsAndDoesNotSendPlaintextConnect()throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            ExecutorService worker=Executors.newSingleThreadExecutor();Future<Integer> record=worker.submit(()->{try(Socket s=server.accept()){int first=s.getInputStream().read();s.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n".getBytes(StandardCharsets.US_ASCII));return first;}});
            try{Profile p=new Profile();p.host="target.example";p.proxy=proxy("https");p.proxy.host="127.0.0.1";p.proxy.port=server.getLocalPort();
                try{ProxyTunnel.open(p,owned->{});fail();}catch(IOException expected){assertEquals("Proxy TLS handshake failed",expected.getMessage());}
                assertEquals(Integer.valueOf(22),record.get(2,TimeUnit.SECONDS));
            }finally{worker.shutdownNow();}
        }
    }
    @Test public void rejectsTargetHeaderInjectionBeforeWriting()throws Exception {
        for(String host:new String[]{"target.example\r\nX-Test: injected","target.example/path",""}){
            ByteArrayOutputStream output=new ByteArrayOutputStream();
            try{ProxyTunnel.negotiate(new ByteArrayInputStream(new byte[0]),output,proxy("http"),host,5555);fail();}catch(IOException expected){assertEquals("Invalid proxy target",expected.getMessage());}
            assertEquals(0,output.size());
        }
    }
    @Test public void routeIdentityIncludesEnabledProxySettings(){Profile a=new Profile(),b=new Profile();a.host=b.host="target.example";assertTrue(a.sameEndpoint(b));b.proxy.enabled=true;b.proxy.host="proxy.example";assertFalse(a.sameEndpoint(b));a.proxy.enabled=true;a.proxy.host="proxy.example";assertTrue(a.sameEndpoint(b));b.proxy.username="other";assertFalse(a.sameEndpoint(b));}
}
