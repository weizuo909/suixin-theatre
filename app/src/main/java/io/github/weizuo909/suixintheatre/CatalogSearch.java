package io.github.weizuo909.suixintheatre;

import org.json.*;
import java.util.*;
import java.io.IOException;

/** Search the source's full index, independently of the discovery filters. */
final class CatalogSearch {
    interface Progress {void update(int done,int total);boolean cancelled();}
    static final class Result {
        final List<JSONObject> items;
        final int totalMatches;
        Result(List<JSONObject> items,int total){this.items=items;this.totalMatches=total;}
    }
    Result find(WebCatalog api,String keyword,Progress progress)throws Exception{
        if(progress.cancelled())throw new InterruptedException();
        JSONObject response=api.search(keyword);
        if(progress.cancelled())throw new InterruptedException();
        return parse(response);
    }
    static Result parse(JSONObject response)throws Exception{
        if(!response.optBoolean("isSuccess",true))throw new IOException("全站搜索暂时不可用，请稍后重试");
        JSONArray rows=response.optJSONArray("searchList");
        if(rows==null)throw new IOException("全站搜索数据格式已变化，请更新应用");
        Map<String,JSONObject> unique=new LinkedHashMap<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            add(unique,row.optJSONObject("video_data"));
            JSONArray works=row.optJSONArray("video_list");
            if(works!=null)for(int j=0;j<works.length();j++)add(unique,works.optJSONObject(j));
        }
        return new Result(new ArrayList<>(unique.values()),Math.max(0,response.optInt("totalCount",0)));
    }
    private static void add(Map<String,JSONObject> results,JSONObject video)throws JSONException{
        if(video==null)return;
        String id=video.optString("series_id"),name=video.optString("series_title",video.optString("series_name"));
        if(!id.matches("[0-9]{1,24}")||name.trim().isEmpty()||results.containsKey(id))return;
        JSONObject item=new JSONObject(video.toString());item.put("series_name",name);
        JSONArray tags=new JSONArray(),categories=video.optJSONArray("category_list");
        if(categories!=null)for(int i=0;i<categories.length();i++){JSONObject category=categories.optJSONObject(i);if(category!=null&&!category.optString("name").isEmpty())tags.put(category.optString("name"));}
        item.put("tags",tags);results.put(id,item);
    }
}
