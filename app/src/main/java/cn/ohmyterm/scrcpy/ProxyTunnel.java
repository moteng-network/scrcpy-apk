package cn.ohmyterm.scrcpy;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.net.ssl.*;

/** Establishes the byte tunnel before ADB, including its independent STLS upgrade. */
final class ProxyTunnel {
    interface Owner { void install(Socket socket)throws IOException; }
    static Socket open(Profile profile,Owner owner)throws IOException {
        ProxyConfig p=profile.proxy;Socket socket=new Socket(java.net.Proxy.NO_PROXY);owner.install(socket);
        try {
            socket.connect(new InetSocketAddress(p.enabled?p.host:profile.host,p.enabled?p.port:profile.port),10000);socket.setTcpNoDelay(true);
            if(p.enabled){
                socket.setSoTimeout(10000);
                if(p.type.equals("https")){
                    SSLSocket secure=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(socket,p.host,p.port,true);
                    owner.install(secure);socket=secure;SSLParameters options=secure.getSSLParameters();options.setEndpointIdentificationAlgorithm("HTTPS");secure.setSSLParameters(options);try{secure.startHandshake();}catch(IOException error){throw new IOException("Proxy TLS handshake failed",error);}
                }
                negotiate(socket.getInputStream(),socket.getOutputStream(),p,profile.host,profile.port);
                socket.setSoTimeout(0);
            }
            return socket;
        }catch(IOException|RuntimeException error){try{socket.close();}catch(IOException ignored){}throw error;}
    }
    static void negotiate(InputStream input,OutputStream output,ProxyConfig proxy,String host,int port)throws IOException {
        String target=host.startsWith("[")&&host.endsWith("]")?host.substring(1,host.length()-1):host;
        if(target.isEmpty()||target.chars().anyMatch(c->Character.isWhitespace(c)||c=='/')||port<1||port>65535)throw new IOException("Invalid proxy target");
        if(!target.contains(":"))target=IDN.toASCII(target);
        if(proxy.type.equals("socks5"))socks(input,output,proxy,target,port);else connect(input,output,proxy,target,port);
    }
    private static int byteValue(InputStream in)throws IOException {int n=in.read();if(n<0)throw new EOFException("Proxy closed during handshake");return n;}
    private static void socks(InputStream input,OutputStream output,ProxyConfig p,String host,int port)throws IOException {
        boolean auth=!p.username.isEmpty();output.write(new byte[]{5,1,(byte)(auth?2:0)});output.flush();
        if(byteValue(input)!=5 || byteValue(input)!=(auth?2:0))throw new IOException("Proxy authentication rejected");
        if(auth){byte[] user=p.username.getBytes(StandardCharsets.UTF_8),pass=p.password.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream packet=new ByteArrayOutputStream();packet.write(1);packet.write(user.length);packet.write(user);packet.write(pass.length);packet.write(pass);output.write(packet.toByteArray());output.flush();
            if(byteValue(input)!=1 || byteValue(input)!=0)throw new IOException("Proxy authentication rejected");
        }
        ByteArrayOutputStream request=new ByteArrayOutputStream();request.write(new byte[]{5,1,0});
        if(host.contains(":")){byte[] address=InetAddress.getByName(host).getAddress();if(address.length!=16)throw new IOException("Invalid proxy target");request.write(4);request.write(address);}
        else {byte[] name=IDN.toASCII(host).getBytes(StandardCharsets.US_ASCII);if(name.length==0||name.length>255)throw new IOException("Invalid proxy target");request.write(3);request.write(name.length);request.write(name);}
        request.write(port>>8);request.write(port);output.write(request.toByteArray());output.flush();
        int version=byteValue(input),status=byteValue(input),reserved=byteValue(input),type=byteValue(input);
        if(version!=5||reserved!=0||status!=0)throw new IOException("Proxy target connection rejected");
        int length=type==1?4:type==4?16:type==3?byteValue(input):-1;if(length<0)throw new IOException("Invalid proxy response");
        for(int i=0;i<length+2;i++)byteValue(input);
    }
    private static void connect(InputStream input,OutputStream output,ProxyConfig p,String host,int port)throws IOException {
        String target=(host.contains(":")?"["+host+"]":host)+":"+port;
        String request="CONNECT "+target+" HTTP/1.1\r\nHost: "+target+"\r\n";
        if(!p.username.isEmpty())request+="Proxy-Authorization: Basic "+Base64.getEncoder().encodeToString((p.username+":"+p.password).getBytes(StandardCharsets.UTF_8))+"\r\n";
        output.write((request+"\r\n").getBytes(StandardCharsets.UTF_8));output.flush();
        ByteArrayOutputStream header=new ByteArrayOutputStream();int tail=0;
        while(header.size()<16384){int value=byteValue(input);header.write(value);tail=(tail<<8)|value;
            if(header.size()>=4 && tail==0x0d0a0d0a){
                String first=new String(header.toByteArray(),StandardCharsets.US_ASCII).split("\r\n",2)[0];
                if(!first.matches("HTTP/1\\.[01] 2[0-9][0-9]( .*)?"))throw new IOException(first.startsWith("HTTP/1.1 407")||first.startsWith("HTTP/1.0 407")?"Proxy authentication rejected":"Proxy target connection rejected");return;
            }
        }
        throw new IOException("Proxy response header too large");
    }
}
