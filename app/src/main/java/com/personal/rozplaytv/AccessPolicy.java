package com.personal.rozplaytv;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class AccessPolicy {
    private static final char[] HEX="0123456789ABCDEF".toCharArray();

    static String deviceCode(byte[] publicKey)throws NoSuchAlgorithmException{
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(publicKey);
        char[] code=new char[32];
        for(int i=0;i<16;i++){
            int b=hash[i]&255;
            code[i*2]=HEX[b>>>4];
            code[i*2+1]=HEX[b&15];
        }
        return new String(code);
    }

    static boolean authorized(String deviceCode,String allowed){
        return allowed!=null&&allowed.matches("[0-9A-F]{32}")&&
            MessageDigest.isEqual(deviceCode.getBytes(StandardCharsets.US_ASCII),allowed.getBytes(StandardCharsets.US_ASCII));
    }

    static boolean validPin(String pin){return pin.matches("[0-9]{6,12}");}

    static long cooldownMillis(int failures){
        if(failures<5)return 0;
        return 30000L<<Math.min(6,failures-5);
    }
}
