package org.overmesh.android;

import java.net.URI;

/** Persist TCP endpoints in the existing saved-radio address field. */
final class TcpEndpoint {
    final String host;
    final int port;
    TcpEndpoint(String host, int port) {
        host=host.trim();
        if(host.startsWith("[")&&host.endsWith("]"))host=host.substring(1,host.length()-1);
        if(host.isEmpty()||host.length()>253||host.matches(".*[\\s/@?#].*")||port<1||port>65535)
            throw new IllegalArgumentException("Enter a host/IP and a port from 1 to 65535");
        this.host=host;this.port=port;
        URI uri=URI.create(address());
        if(uri.getHost()==null)throw new IllegalArgumentException("Enter a valid host or IP address");
    }
    String address(){return "tcp://"+(host.contains(":")?"["+host+"]":host)+":"+port;}
    static TcpEndpoint parse(String address){
        URI uri=URI.create(address);
        if(!"tcp".equals(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||
                (uri.getRawPath()!=null&&!uri.getRawPath().isEmpty())||uri.getRawQuery()!=null||uri.getRawFragment()!=null)
            throw new IllegalArgumentException("Invalid saved TCP endpoint");
        return new TcpEndpoint(uri.getHost(),uri.getPort());
    }
}
