package cn.ohmyterm.scrcpy;

import java.net.*;
import java.util.*;

final class LocalAddresses {
    static List<String> list(){
        List<String> result=new ArrayList<>();
        try{for(NetworkInterface nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
            if(!nic.isUp())continue;
            for(InetAddress address:Collections.list(nic.getInetAddresses())){
                if(address.isAnyLocalAddress()||address.isMulticastAddress())continue;
                String value=address.getHostAddress();if(value!=null)result.add(nic.getName()+" · "+value);
            }
        }}catch(SocketException ignored){}
        Collections.sort(result);return result;
    }
}
