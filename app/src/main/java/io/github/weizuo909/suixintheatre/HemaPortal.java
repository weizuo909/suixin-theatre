package io.github.weizuo909.suixintheatre;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;

/** Guest mobile catalog and on-demand media resolution. Never confirms a payment.
 * Protocol reference: github.com/Gavinme/hmjc-flutter (PortalApi/ContentRepository).
 * Web SEO pages expose only previews; mobile directory IDs are not media URLs.
 */
final class HemaPortal {
    interface Transport { JSONObject send(String route,JSONObject body,JSONObject identity)throws Exception; }
    private final Transport transport;
    private final JSONObject identity=new JSONObject();
    private SharedPreferences preferences;
    private String userId="";

    HemaPortal(){this(HemaPortal::send);}
    HemaPortal(Transport transport){this.transport=transport;}
    synchronized void initialize(Context context){
        preferences=context.getSharedPreferences("hema_guest",Context.MODE_PRIVATE);
        userId=preferences.getString("user_id","");
    }
    private synchronized JSONObject identity()throws Exception{
        if(identity.length()==0){
            String device=preferences==null?"":preferences.getString("device","");
            long installed=preferences==null?0:preferences.getLong("installed",0);
            if(device.isEmpty())device=UUID.randomUUID().toString().replace("-","");
            if(installed==0)installed=System.currentTimeMillis();
            String temporary="A"+new SimpleDateFormat("yyyyMMddHHmmssSSS",Locale.ROOT).format(new Date(installed))+device.substring(0,6);
            if(preferences!=null)preferences.edit().putString("device",device).putLong("installed",installed).apply();
            identity.put("version","1.4.0").put("pname","com.dz.hmjc").put("channelCode","Google")
                .put("utdidTmp",temporary).put("utdid",device).put("token","").put("os","android")
                .put("osv",android.os.Build.VERSION.RELEASE).put("brand",android.os.Build.BRAND)
                .put("model",android.os.Build.MODEL).put("manu",android.os.Build.MANUFACTURER)
                .put("launch","shortcut").put("mchid","Google").put("nchid","Google")
                .put("session1",device).put("oaid","").put("imei","").put("startScene","shortcut")
                .put("installTime",installed).put("p",9);
        }
        return new JSONObject(identity.toString()).put("userId",userId).put("session2",Long.toString(System.currentTimeMillis()));
    }
    private synchronized void ensureGuest()throws Exception{
        if(!userId.isEmpty())return;
        JSONObject data=payload(transport.send("1103",new JSONObject().put("oaid","").put("userAgent",WebCatalog.UA)
            .put("requestType",1).put("activeType",1).put("isFirstLaunch",true).put("todayLaunchNums",1)
            .put("launchTime",System.currentTimeMillis()),identity()));
        JSONObject user=data.optJSONObject("userInfoVo");
        String id=user==null?data.optString("userId"):user.optString("userId");
        if(id.isEmpty())throw new IOException("星河暂未返回访客信息，请重试");
        userId=SourceCatalog.numeric(id);
        if(preferences!=null)preferences.edit().putString("user_id",userId).apply();
    }
    JSONObject request(String route,JSONObject body)throws Exception{
        ensureGuest();JSONObject response=transport.send(route,body,identity());
        // A stale guest is refreshed once. Content failures never create retry loops.
        if(response.optInt("code",-1)==9){synchronized(this){userId="";if(preferences!=null)preferences.edit().remove("user_id").apply();ensureGuest();}response=transport.send(route,body,identity());}
        return payload(response);
    }
    static JSONObject payload(JSONObject response)throws Exception{
        if(response.optInt("code",-1)!=0)throw new IOException("星河接口暂不可用（"+response.optInt("code",-1)+"）");
        Object data=response.opt("data");
        if(data instanceof JSONObject)return (JSONObject)data;
        if(data instanceof String)return new JSONObject((String)data);
        throw new IOException("星河接口数据格式已变化");
    }
    private static JSONObject send(String route,JSONObject body,JSONObject identity)throws Exception{
        if(!Arrays.asList("1103","1132","1133").contains(route))throw new IOException("不支持的内容请求");
        Map<String,String> headers=new HashMap<>();headers.put("datas",identity.toString());
        // This public mobile protocol marker selects JSON transport, not a user credential.
        headers.put("wetruwtty","mhdfiheowjfcslkjfwojo636");
        Exception failure=null;
        for(String host:new String[]{"freevideo.zqqds.cn","freevideo.dzkjk.cn"}){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            try{return new JSONObject(SourceCatalog.request("https://"+host+"/free-video-portal/portal/"+route,body,SourceCatalog.Hema.ORIGIN,headers));}
            catch(InterruptedException e){throw e;}catch(Exception e){failure=e;}
        }
        throw new IOException("星河连接失败，请重试",failure);
    }
    JSONArray chapters(String bookId,int expected)throws Exception{
        SourceCatalog.numeric(bookId);
        if(expected<1||expected>5000)throw new IOException("星河未提供有效的完整集数");
        TreeMap<Integer,JSONObject> all=new TreeMap<>();Map<String,Integer> ids=new HashMap<>();
        for(int min=0;min<expected;min+=100){
            JSONObject data=request("1132",new JSONObject().put("bookId",bookId).put("chapterMin",min).put("chapterMax",min+100));
            JSONArray rows=data.optJSONArray("chapterList");if(rows==null)throw new IOException("星河未返回剧集目录");
            int before=all.size();
            for(JSONObject row:SourceCatalog.objects(rows)){
                int index=row.optInt("chapterIndex");String id=SourceCatalog.numeric(row.optString("chapterId"));
                if(index<1||index>expected||ids.containsKey(id)&&ids.get(id)!=index||all.containsKey(index)&&!id.equals(all.get(index).optString("chapterId")))throw new IOException("星河剧集编号不一致，请重试");
                all.put(index,row);ids.put(id,index);
            }
            if(all.size()==expected)break;
            if(all.size()==before)throw new IOException("星河剧集目录未加载完整，请重试");
        }
        if(all.size()!=expected)throw new IOException("星河剧集目录未加载完整（"+all.size()+"/"+expected+"），请重试");
        JSONArray result=new JSONArray();for(JSONObject row:all.values())result.put(row);return result;
    }
    String resolve(String bookId,String chapterId,int index)throws Exception{
        JSONObject data=request("1133",new JSONObject().put("bookId",SourceCatalog.numeric(bookId))
            .put("chapterId",SourceCatalog.numeric(chapterId)).put("confirmPay",0).put("autoPayFlag",false));
        return mediaUrl(data,bookId,chapterId,index);
    }
    static String mediaUrl(JSONObject data,String bookId,String chapterId,int index)throws Exception{
        if(!bookId.equals(data.optString("bookId")))throw new IOException("星河返回的剧目不匹配");
        for(JSONObject row:SourceCatalog.objects(data.optJSONArray("chapterInfo"))){
            if(!chapterId.equals(row.optString("chapterId")))continue;
            if(row.optInt("chapterIndex")!=index)throw new IOException("星河返回的集数不匹配");
            if(row.optDouble("cost",0)!=0)throw new IOException("该集需要在原平台开通，本应用不会自动付费");
            JSONObject content=row.optJSONObject("content");
            if(content!=null)for(String key:new String[]{"mp41080p","mp4720p","mp4","m3u81080p","m3u8720p","m3u8"}){String url=content.optString(key);if(SourceCatalog.media(url))return url;}
            throw new IOException("该集暂未提供可播放地址，请稍后重试");
        }
        throw new IOException("星河未返回所选集数的播放信息");
    }
}
