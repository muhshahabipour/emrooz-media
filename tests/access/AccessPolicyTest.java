package com.personal.rozplaytv;

import java.security.KeyPairGenerator;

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
        System.out.println("Access policy: 10 checks passed");
    }
    private static void check(boolean condition,String label){
        if(!condition)throw new AssertionError(label);
    }
}
