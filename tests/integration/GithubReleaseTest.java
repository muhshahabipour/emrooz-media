package com.personal.rozplaytv;

import org.json.JSONArray;
import org.json.JSONObject;

public final class GithubReleaseTest {
    private static final String REPO="example/rooz-tv";
    private static final String ASSET_ROOT="https://github.com/"+REPO+"/releases/download/";

    public static void main(String[] args)throws Exception{
        JSONObject asset=new JSONObject().put("name","Download-Rooz-0.10.0.apk")
            .put("state","uploaded").put("size",500)
            .put("browser_download_url",ASSET_ROOT+"v0.10.0/Download-Rooz-0.10.0.apk");
        JSONObject release=new JSONObject().put("tag_name","v0.10.0").put("assets",new JSONArray().put(asset));
        GithubRelease newer=GithubRelease.newer(release,REPO,"0.9.0");
        if(newer==null||!"0.10.0".equals(newer.version)||newer.size!=500)throw new AssertionError("Newer patch must be selected numerically");
        if(!newer.required)throw new AssertionError("Legacy release without a mode must be required");
        if(!("https://github.com/"+REPO+"/releases/tag/v0.10.0").equals(newer.pageUrl))
            throw new AssertionError("Update button must open the versioned release page");
        checkMode(release,"Update mode: optional\r\n\r\nBug fixes",false);
        checkMode(release,"Update mode: required\n\nBug fixes",true);
        checkMode(release,"Update mode: unknown",true);
        checkMode(release,"Release notes\nUpdate mode: optional",true);
        reject(release,REPO,"0.10.0");
        reject(release,REPO,"1.0.0");
        reject(release,"example/other","0.9.0");
        release.put("prerelease",true);reject(release,REPO,"0.9.0");
        release.put("prerelease",false).put("draft",true);reject(release,REPO,"0.9.0");
        release.put("draft",false);
        asset.put("name","Download-Rooz-0.10.0.zip");reject(release,REPO,"0.9.0");
        asset.put("name","Download-Rooz-0.10.0.apk").put("size",GithubRelease.MAX_APK_BYTES+1);
        reject(release,REPO,"0.9.0");
        System.out.println("GitHub release selection and update mode: 14 checks passed");
    }

    private static void checkMode(JSONObject release,String notes,boolean required)throws Exception{
        release.put("body",notes);
        GithubRelease selected=GithubRelease.newer(release,REPO,"0.9.0");
        if(selected==null||selected.required!=required)throw new AssertionError("Unexpected update mode for "+notes);
    }

    private static void reject(JSONObject release,String repository,String installedVersion){
        if(GithubRelease.newer(release,repository,installedVersion)!=null)throw new AssertionError("Unexpected update");
    }
}
