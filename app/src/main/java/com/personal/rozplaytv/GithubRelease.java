package com.personal.rozplaytv;

import org.json.JSONArray;
import org.json.JSONObject;

/** Release metadata for the single universal Android TV APK. */
final class GithubRelease {
    static final long MAX_APK_BYTES=50L*1024*1024;

    final String version;
    final String url;
    final String pageUrl;
    final String apiUrl;
    final String digest;
    final long size;
    final boolean required;

    private GithubRelease(String version,String url,String pageUrl,String apiUrl,String digest,long size,boolean required){
        this.version=version;
        this.url=url;
        this.pageUrl=pageUrl;
        this.apiUrl=apiUrl;
        this.digest=digest;
        this.size=size;
        this.required=required;
    }

    static GithubRelease newer(JSONObject release,String repository,String installedVersion){
        String tag=release.optString("tag_name");
        String version=tag.startsWith("v")?tag.substring(1):tag;
        if(release.optBoolean("draft")||release.optBoolean("prerelease")||
                !isVersion(version)||!isVersion(installedVersion)||compare(version,installedVersion)<=0)return null;
        JSONArray assets=release.optJSONArray("assets");
        if(assets==null)return null;
        String header=release.optString("body").split("\\r?\\n",2)[0].trim();
        boolean required=!"Update mode: optional".equals(header);
        String name="Download-Rooz-"+version+".apk";
        String base="https://github.com/"+repository+"/releases/";
        String url=base+"download/"+tag+"/"+name;
        String pageUrl=base+"tag/"+tag;
        for(int i=0;i<assets.length();i++){
            JSONObject asset=assets.optJSONObject(i);
            if(asset==null||!name.equals(asset.optString("name"))||
                    !"uploaded".equals(asset.optString("state"))||
                    !url.equalsIgnoreCase(asset.optString("browser_download_url")))continue;
            long size=asset.optLong("size",-1);
            String digest=asset.isNull("digest")?"":asset.optString("digest");
            long assetId=asset.optLong("id",-1);
            String apiUrl=assetId>0?"https://api.github.com/repos/"+repository+"/releases/assets/"+assetId:"";
            if(!apiUrl.equalsIgnoreCase(asset.optString("url")))apiUrl="";
            if(size>0&&size<=MAX_APK_BYTES&&(digest.isEmpty()||digest.matches("sha256:[0-9a-fA-F]{64}")))
                return new GithubRelease(version,url,pageUrl,apiUrl,digest,size,required);
        }
        return null;
    }

    private static boolean isVersion(String value){
        return value!=null&&value.matches("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})");
    }

    private static int compare(String a,String b){
        String[] left=a.split("\\."),right=b.split("\\.");
        for(int i=0;i<left.length;i++){
            int result=Integer.compare(Integer.parseInt(left[i]),Integer.parseInt(right[i]));
            if(result!=0)return result;
        }
        return 0;
    }
}
