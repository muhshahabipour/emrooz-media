package com.personal.rozplaytv;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPairGenerator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class AccessPolicyTest {
    public static void main(String[] args)throws Exception{
        KeyPairGenerator generator=KeyPairGenerator.getInstance("EC");
        generator.initialize(256);
        byte[] key=generator.generateKeyPair().getPublic().getEncoded();
        String device=AccessPolicy.deviceCode(key);
        String other=AccessPolicy.deviceCode(generator.generateKeyPair().getPublic().getEncoded());
        check(device.matches("[0-9A-F]{32}"),"Code format");
        check(device.equals(AccessPolicy.deviceCode(key)),"Stable for the same key");
        check(AccessPolicy.authorized(device,device),"Matching device");
        check(!AccessPolicy.authorized(other,device),"Second device denied");
        check(!AccessPolicy.authorized(device,"")&&!AccessPolicy.authorized(device,null),"Enrollment build denied");
        check(!AccessPolicy.authorized(device,device+"F"),"Malformed binding denied");
        check(!AccessPolicy.validPin("12345")&&AccessPolicy.validPin("123456")&&AccessPolicy.validPin("000000"),"PIN length");
        check(!AccessPolicy.validPin("1234567890123")&&!AccessPolicy.validPin("123e56"),"PIN format");
        check(AccessPolicy.cooldownMillis(4)==0&&AccessPolicy.cooldownMillis(5)==30000,"Retry limit starts on attempt five");
        check(AccessPolicy.cooldownMillis(6)==60000&&AccessPolicy.cooldownMillis(12)==1920000,"Bounded exponential delay");
        File publicApk=archive(AccessPolicy.PUBLIC_INSTALL,"public");
        File privateApk=archive(AccessPolicy.DEVICE_BINDING,device);
        File enrollmentApk=archive("enrollment-fixture","");
        File invalidApk=archive(AccessPolicy.PUBLIC_INSTALL,"private");
        try{
            check(AccessPolicy.matchesUpdate(publicApk,true,null),"Public update requires no device code");
            check(!AccessPolicy.matchesUpdate(privateApk,true,device),"Public install rejects a private APK");
            check(!AccessPolicy.matchesUpdate(publicApk,false,device),"Private install retains its device binding");
            check(AccessPolicy.matchesUpdate(privateApk,false,device),"Private update matches its device");
            check(!AccessPolicy.matchesUpdate(privateApk,false,other),"Private update rejects a different device");
            check(!AccessPolicy.matchesUpdate(enrollmentApk,true,null),"Enrollment is not a public update");
            check(!AccessPolicy.matchesUpdate(invalidApk,true,null),"Invalid public marker is rejected");
        }finally{
            for(File file:new File[]{publicApk,privateApk,enrollmentApk,invalidApk})Files.deleteIfExists(file.toPath());
        }
        System.out.println("Access policy: 17 checks passed");
    }

    private static File archive(String asset,String value)throws Exception{
        File file=Files.createTempFile("rooz-update-",".apk").toFile();
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(file.toPath()))){
            zip.putNextEntry(new ZipEntry("assets/"+asset));
            zip.write(value.getBytes(StandardCharsets.US_ASCII));
            zip.closeEntry();
        }
        return file;
    }
    private static void check(boolean condition,String label){
        if(!condition)throw new AssertionError(label);
    }
}
