package com.personal.rozplaytv;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class AccessPolicy {
    static final String PUBLIC_INSTALL="public-install.txt";
    static final String DEVICE_BINDING="allowed-device.txt";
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
        return deviceCode!=null&&allowed!=null&&allowed.matches("[0-9A-F]{32}")&&
            MessageDigest.isEqual(deviceCode.getBytes(StandardCharsets.US_ASCII),allowed.getBytes(StandardCharsets.US_ASCII));
    }

    static boolean matchesUpdate(File apk,boolean installedPublic,String deviceCode)throws IOException{
        try(ZipFile archive=new ZipFile(apk)){
            ZipEntry publicEntry=archive.getEntry("assets/"+PUBLIC_INSTALL);
            ZipEntry binding=archive.getEntry("assets/"+DEVICE_BINDING);
            if(installedPublic){
                if(publicEntry==null||binding!=null)return false;
                try(InputStream input=archive.getInputStream(publicEntry)){return isPublicMarker(input);}
            }
            if(publicEntry!=null||binding==null||binding.getSize()!=32)return false;
            try(InputStream input=archive.getInputStream(binding)){return authorized(deviceCode,readBinding(input));}
        }
    }

    static boolean isPublicMarker(InputStream input)throws IOException{
        return "public".equals(readBinding(input));
    }

    static String readBinding(InputStream input)throws IOException{
        ByteArrayOutputStream output=new ByteArrayOutputStream(32);
        int value;
        while((value=input.read())!=-1){
            if(output.size()==32)return "";
            output.write(value);
        }
        return new String(output.toByteArray(),StandardCharsets.US_ASCII);
    }

    static boolean validPin(String pin){return pin.matches("[0-9]{6,12}");}

    static long cooldownMillis(int failures){
        if(failures<5)return 0;
        return 30000L<<Math.min(6,failures-5);
    }
}
