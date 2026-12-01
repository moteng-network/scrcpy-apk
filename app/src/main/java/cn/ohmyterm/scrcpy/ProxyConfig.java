package cn.ohmyterm.scrcpy;

import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

final class ProxyConfig {
    boolean enabled;
    String type="socks5",host="",username="",password="";
    int port=1080;
    static ProxyConfig from(JSONObject j){
        ProxyConfig p=new ProxyConfig();if(j==null)return p;
        p.enabled=j.optBoolean("enabled",false);p.type=j.optString("type","socks5");p.host=j.optString("host","");p.port=j.optInt("port",1080);
        p.username=j.optString("username","");p.password=j.optString("password","");return p;
    }
    JSONObject json()throws JSONException{return new JSONObject().put("enabled",enabled).put("type",type).put("host",host).put("port",port).put("username",username).put("password",password);}
    void validate(){
        if(!enabled)return;
        if(!type.equals("http")&&!type.equals("https")&&!type.equals("socks5") || host.isEmpty() || host.contains("://") || host.chars().anyMatch(c->Character.isWhitespace(c)||c=='/') || port<1 || port>65535)
            throw new IllegalArgumentException(UiText.text(R.string.proxy_invalid));
        if(username.contains(":") || username.getBytes(StandardCharsets.UTF_8).length>255 || password.getBytes(StandardCharsets.UTF_8).length>255 || username.isEmpty()&&!password.isEmpty())
            throw new IllegalArgumentException(UiText.text(R.string.proxy_credentials_invalid));
    }
    @Override public boolean equals(Object value){if(!(value instanceof ProxyConfig))return false;ProxyConfig p=(ProxyConfig)value;return enabled==p.enabled && (!enabled || port==p.port&&type.equals(p.type)&&host.equals(p.host)&&username.equals(p.username)&&password.equals(p.password));}
    @Override public int hashCode(){return enabled?Objects.hash(type,host,port,username,password):0;}
}
