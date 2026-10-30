package com.ngtoan.cinema.application.auth;

import java.net.URI;

public final class GoogleAvatar {
    private GoogleAvatar() {}
    public static String safe(String value) {
        if(value==null||value.length()>512)return null;
        try {
            var u=URI.create(value);var host=u.getHost();
            if(!"https".equals(u.getScheme())||u.getRawUserInfo()!=null||u.getPort()!=-1||u.getFragment()!=null||host==null)return null;
            // Google profile pictures are served from googleusercontent.com; no arbitrary proxying.
            if(!host.matches("lh[0-9]+\\.googleusercontent\\.com"))return null;
            return u.toASCIIString().length()<=512?u.toASCIIString():null;
        }catch(IllegalArgumentException e){return null;}
    }
}
