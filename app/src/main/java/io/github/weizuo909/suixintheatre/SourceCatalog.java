package io.github.weizuo909.suixintheatre;

import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

/** Explicit, reviewed adapters. Remote scripts are never executed by the app. */
final class SourceCatalog {
    interface Source {
        String id(); String name();
        Page fetch(String keyword,int page)throws Exception;
        default Page fetchCategory(String category,int page)throws Exception{return fetch("",page);}
        JSONObject detail(String id)throws Exception;
    }
    static final class Page {
        final List<JSONObject> items; final boolean more; final int total;
        Page(List<JSONObject> items,boolean more,int total){this.items=items;this.more=more;this.total=total;}
    }
    final List<Source> sources;
    SourceCatalog(List<Source> sources){this.sources=new ArrayList<>(sources);}
    // Only reviewed sources. Wujin/Subo remain excluded after embedded ads were observed.
    SourceCatalog(WebCatalog web){sources=Arrays.asList(new Hongguo(web),new Hema(),new Cms("liangzi","长剧 · 量子","https://lzzyapi.com/api.php/provide/vod/",13,new int[]{13,14,15,16,21,22,23,24}),
        new Cms("short_baofeng","暴风","https://apibfzy.com/api.php/provide/vod/",58,new int[]{58}),
        new MovieCms("movie_liangzi","电影 · 量子","https://lzzyapi.com/api.php/provide/vod/",new int[]{6,7,8,9,10,11,12,20,49}),
        new MovieCms("movie_feifan","电影 · 非凡","https://api.ffzyapi.com/api.php/provide/vod/",new int[]{6,7,8,9,10,11,12,20}),
        new MovieCms("movie_baofeng","电影 · 暴风","https://apibfzy.com/api.php/provide/vod/",new int[]{21,22,25,24,23,26,27,28,50}));}
    void initialize(android.content.Context context){for(Source source:sources)if(source instanceof Hema)((Hema)source).portal.initialize(context);}
    String playUrl(JSONObject detail,int index)throws Exception{
        JSONArray ids=detail.getJSONArray("vid_list");if(index<0||index>=ids.length())throw new IOException("无效的集数");
        if(sourceId(detail).equals("hema")&&detail.optBoolean("resolve_on_play"))return ((Hema)source("hema")).portal.resolve(detail.getString("source_item_id"),ids.getString(index),index+1);
        String url = ids.getString(index);
        if (sourceId(detail).equals("hongguo")) {
            String series = detail.optString("source_item_id", detail.optString("series_id"));
            url = ((Hongguo) source("hongguo")).web.play(series, url).optString("main_url");
        }
        if (!media(url)) throw new IOException("该集暂未提供可播放地址");
        return url;
    }
    Source source(String id)throws IOException{for(Source s:sources)if(s.id().equals(id))return s;throw new IOException("此来源暂不支持，请重新搜索");}
    static String sourceId(JSONObject item){return item.optString("source_id","hongguo");}
    static String sourceName(JSONObject item){String id=sourceId(item);return id.equals("hongguo")?"拾光":id.equals("hema")?"星河":id.equals("short_baofeng")?"暴风":id.equals("liangzi")?"长剧 · 量子":id.equals("movie_liangzi")?"电影 · 量子":id.equals("movie_feifan")?"电影 · 非凡":id.equals("movie_baofeng")?"电影 · 暴风":"其他来源";}
    JSONObject detail(JSONObject brief)throws Exception {
        Source s=source(sourceId(brief));
        return s.detail(brief.optString("source_item_id",brief.optString("series_id")));
    }
    static String numeric(String id)throws IOException{if(!id.matches("[0-9]{1,24}"))throw new IOException("无效节目编号");return id;}
    static String encode(String s)throws Exception{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}
    static boolean media(String value){try{URI u=new URI(value);return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getPath().toLowerCase(Locale.ROOT).matches(".*\\.(mp4|m3u8)$");}catch(Exception e){return false;}}
    static String request(String address,JSONObject body,String origin)throws Exception {
        return request(address,body,origin,Collections.emptyMap());
    }
    static String request(String address,JSONObject body,String origin,Map<String,String> headers)throws Exception {
        Map<String,String> all=new HashMap<>(headers);
        if(body!=null){all.put("pname",new URL(address).getHost());all.put("tmpid",UUID.randomUUID().toString().replace("-","").substring(0,16));}
        return new String(NetworkClients.bytes(address,body==null?null:body.toString(),origin+"/",all,8*1024*1024),"UTF-8");
    }
    static List<JSONObject> objects(JSONArray rows){List<JSONObject> items=new ArrayList<>();if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject o=rows.optJSONObject(i);if(o!=null)items.add(o);}return items;}
    static JSONObject identify(JSONObject item,String source,String name,String id)throws Exception{
        numeric(id);item.put("source_id",source).put("source_name",name).put("source_item_id",id);
        item.put("series_id",source.equals("hongguo")?id:source+":"+id);return item;
    }
    static final class Hongguo implements Source {
        final WebCatalog web;Hongguo(WebCatalog web){this.web=web;}public String id(){return "hongguo";}public String name(){return "拾光";}
        public Page fetch(String keyword,int page)throws Exception{
            List<JSONObject> items;int total;boolean more;
            if(keyword.isEmpty()){JSONObject data=web.category("real-drama","",page),p=data.getJSONObject("pagination");items=objects(data.getJSONArray("recommendList"));total=p.optInt("total");more=page<p.optInt("totalPages",1);}
            else{CatalogSearch.Result r=CatalogSearch.parse(web.search(keyword));items=r.items;total=r.totalMatches;more=false;}
            List<JSONObject> tagged=new ArrayList<>();for(JSONObject item:items)tagged.add(identify(new JSONObject(item.toString()),id(),name(),item.getString("series_id")));
            return new Page(tagged,more,total);
        }
        public JSONObject detail(String id)throws Exception{return web.detail(id);}
    }
    static class Cms implements Source {
        final String key,label,base;final int category;final Set<Integer> allowed=new LinkedHashSet<>();
        Cms(String key,String label,String base,int category,int[] types){this.key=key;this.label=label;this.base=base;this.category=category;for(int t:types)allowed.add(t);}
        public String id(){return key;}public String name(){return label;}
        JSONObject get(String action,String query)throws Exception{JSONObject j=new JSONObject(request(base+"?ac="+action+"&"+query,null,new URL(base).getProtocol()+"://"+new URL(base).getHost()));if(j.optInt("code")!=1||j.optJSONArray("list")==null)throw new IOException("来源数据格式已变化");return j;}
        public Page fetch(String keyword,int page)throws Exception{
            // The CMS list action omits artwork and playback lines; detail supports paginated browse and search.
            // Search across all categories is filtered again locally to this adapter's category.
            // CMS parent categories do not consistently include their children.
            JSONObject data=get("detail",(keyword.isEmpty()?"t="+category+"&":"")+"pg="+page+(keyword.isEmpty()?"":"&wd="+encode(keyword)));
            List<JSONObject> items=new ArrayList<>();for(JSONObject row:objects(data.getJSONArray("list")))if(allowed.contains(row.optInt("type_id"))&&!row.optString("vod_name").trim().isEmpty()){items.add(normalize(row));}
            return new Page(items,page<data.optInt("pagecount",1),data.optInt("total"));
        }
        JSONObject normalize(JSONObject row)throws Exception{
            JSONObject item=identify(new JSONObject(),key,label,row.getString("vod_id"));
            JSONArray urls=new JSONArray(),names=new JSONArray();
            JSONArray routes=new JSONArray();String[] routeNames=row.optString("vod_play_from").split("\\$\\$\\$");int routeIndex=0;
            for(String line:row.optString("vod_play_url").split("\\$\\$\\$")){
                JSONArray candidate=new JSONArray(),routeLabels=new JSONArray();
                for(String entry:line.split("#")){int at=entry.indexOf('$');if(at>0&&media(entry.substring(at+1))){candidate.put(entry.substring(at+1));routeLabels.put(entry.substring(0,at));}}
                String routeName=routeIndex<routeNames.length?routeNames[routeIndex].trim():"";
                if(candidate.length()>0)routes.put(new JSONObject().put("id",routeIdentity(routeName,candidate)).put("name",routeName.isEmpty()?"默认线路":routeName).put("urls",candidate).put("names",routeLabels));routeIndex++;
                if(candidate.length()>urls.length()){urls=candidate;names=routeLabels;}
            }
            item.put("play_routes",routes).put("updated_at",timestamp(row.optString("vod_time")));
            int count=urls.length();
            JSONArray genres=new JSONArray(),labels=new JSONArray().put(row.optString("type_name","国产剧"));
            JSONArray aliases=new JSONArray();
            String subtitle=row.optString("vod_sub").trim(),english=row.optString("vod_en").trim();
            if(!subtitle.isEmpty())aliases.put(subtitle);
            if(!english.isEmpty())aliases.put(english);
            for(String raw:row.optString("vod_class").split("[,，]")){String genre=raw.trim();if(!genre.isEmpty()){genres.put(genre);labels.put(genre);}}
            item.put("series_name",row.optString("vod_name").trim()).put("series_cover",row.optString("vod_pic"))
                .put("series_intro",row.optString("vod_content",row.optString("vod_blurb")).replaceAll("<[^>]+>"," ").replace("&nbsp;"," "))
                .put("episode_cnt",count).put("accessible_episode_cnt",count).put("episode_names",names)
                .put("episode_summary",count==0?"集数待查看":count==1&&names.optString(0).contains("全集")?"全集合辑":"已更新 "+count+" 集")
                .put("vid_list",urls).put("play_urls",urls).put("play_referer",count>0?new URL(urls.getString(0)).getProtocol()+"://"+new URL(urls.getString(0)).getHost()+"/":new URL(base).getProtocol()+"://"+new URL(base).getHost()+"/")
                .put("tags",labels).put("series_genres",genres).put("series_year",row.optString("vod_year")).put("series_area",row.optString("vod_area"))
                .put("series_aliases",aliases).put("series_douban_id",row.optString("vod_douban_id")).put("series_language",row.optString("vod_lang"));
            return item;
        }
        static String routeIdentity(String name,JSONArray urls)throws Exception{
            if(!name.isEmpty())return "provider:"+name;
            SortedSet<String> origins=new TreeSet<>();
            for(int i=0;i<urls.length();i++){URI uri=new URI(urls.getString(i));origins.add(uri.getScheme()+"://"+uri.getAuthority());}
            return "origin:"+String.join(",",origins);
        }
        static String remoteArea(String area){return CatalogModels.normalizeRegion(area).replace("中国大陆","大陆").replace("中国香港","香港").replace("中国台湾","台湾");}
        boolean supportsRemoteYear(){return true;}
        boolean supportsRemoteArea(){return !key.equals("movie_baofeng");}
        static long timestamp(String text){try{java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA);format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));format.setLenient(false);return format.parse(text).getTime();}catch(Exception e){return 0;}}
        Page fetchFiltered(int type,CatalogModels.Filter filter,int page)throws Exception{
            String query="pg="+page+(filter.query.isEmpty()?"&t="+type:"&wd="+encode(filter.query));
            if(key.equals("short_baofeng")&&!filter.query.isEmpty())query+="&t="+category;
            if(supportsRemoteYear()&&!filter.year.isEmpty()&&!filter.year.equals("更早"))query+="&year="+encode(filter.year);
            if(supportsRemoteArea()&&!filter.area.isEmpty()&&!filter.area.equals("其他地区")&&!filter.area.equals("欧美")&&!filter.area.equals("日韩"))query+="&area="+encode(remoteArea(filter.area));
            JSONObject data=get("detail",query);List<JSONObject> items=new ArrayList<>();
            for(JSONObject row:objects(data.getJSONArray("list")))if(allowed.contains(row.optInt("type_id"))&&(!filter.query.isEmpty()||row.optInt("type_id")==type)&&!row.optString("vod_name").trim().isEmpty()){
                JSONObject item = normalize(row);
                if (!key.equals("short_baofeng") || item.getJSONArray("vid_list").length() > 0) items.add(item);
            }
            return new Page(items,page<data.optInt("pagecount",1),0);
        }
        public JSONObject detail(String id)throws Exception{
            for(JSONObject row:objects(get("detail","ids="+numeric(id)).getJSONArray("list")))if(id.equals(row.optString("vod_id"))&&allowed.contains(row.optInt("type_id")))return new JSONObject().put("seriesDetail",normalize(row));
            throw new IOException("此节目已下架或分类已变化");
        }
    }
    static class MovieCms extends Cms {
        static final String[] GENRES={"动作","喜剧","爱情","科幻","恐怖","剧情","战争","纪录","动画"};
        final Map<String,Integer> genres=new LinkedHashMap<>();
        MovieCms(String key,String label,String base,int[] types){super(key,label,base,types[5],types);for(int i=0;i<types.length;i++)genres.put(GENRES[i],types[i]);}
        boolean supports(String genre){return genres.containsKey(genre);}
        public Page fetchCategory(String genre,int page)throws Exception{
            Integer type=genres.get(genre);if(type==null)throw new IOException("此来源暂无该电影分类");
            JSONObject data=get("detail","t="+type+"&pg="+page);List<JSONObject> items=new ArrayList<>();
            for(JSONObject row:objects(data.getJSONArray("list")))if(row.optInt("type_id")==type&&!row.optString("vod_name").trim().isEmpty()){JSONObject movie=normalize(row);if(movie.getJSONArray("vid_list").length()>0)items.add(movie);}
            return new Page(items,page<data.optInt("pagecount",1),data.optInt("total"));
        }
        @Override public Page fetch(String keyword,int page)throws Exception{
            Page pageData=super.fetch(keyword,page);List<JSONObject> playable=new ArrayList<>();
            for(JSONObject item:pageData.items)if(item.getJSONArray("vid_list").length()>0)playable.add(item);
            return new Page(playable,pageData.more,pageData.total);
        }
        @Override JSONObject normalize(JSONObject row)throws Exception{
            JSONObject item=super.normalize(row);int count=item.optInt("episode_cnt");
            item.put("is_movie",true).put("movie_genre",row.optString("type_name"))
                .put("movie_aliases",new JSONArray(item.getJSONArray("series_aliases").toString()))
                .put("movie_douban_id",row.optString("vod_douban_id"))
                .put("episode_summary",count==0?"播放地址待查看":count==1?"正片":"分 "+count+" 段");
            return item;
        }
    }
    static final class Hema implements Source {
        static final String ORIGIN="https://www.kuaikaw.cn";
        final HemaPortal portal=new HemaPortal();
        public String id(){return "hema";}public String name(){return "星河";}
        static JSONObject page(String path)throws Exception{
            String html=request(ORIGIN+path,null,ORIGIN);Matcher m=Pattern.compile("<script[^>]*id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>",Pattern.DOTALL).matcher(html);
            if(!m.find())throw new IOException("星河网页数据格式已变化");return new JSONObject(m.group(1)).getJSONObject("props").getJSONObject("pageProps");
        }
        JSONObject normalize(JSONObject row)throws Exception{
            JSONObject item=identify(new JSONObject(),id(),name(),row.getString("bookId"));JSONArray tags=new JSONArray();for(JSONObject t:objects(row.optJSONArray("bookTypeThree")))tags.put(t.optString("name"));
            return item.put("series_name",row.optString("bookName")).put("series_cover",row.optString("coverWap",row.optString("wapUrl"))).put("series_intro",row.optString("introduction")).put("episode_cnt",row.optInt("totalChapterNum")).put("tags",tags);
        }
        public Page fetch(String keyword,int index)throws Exception{
            LinkedHashMap<String,JSONObject> items=new LinkedHashMap<>();int total=0;boolean more=false;
            if(keyword.isEmpty()){
                JSONObject data=page(index==1?"/browse":"/browse/0/"+index);for(JSONObject row:objects(data.getJSONArray("bookList"))){JSONObject item=normalize(row);items.put(item.getString("series_id"),item);}more=index<data.optInt("pages",1);total=0;
            }else{
                JSONObject response=new JSONObject(request(ORIGIN+"/seo/video/6007",new JSONObject().put("sourceType",1).put("keyword",keyword).put("index",index),ORIGIN));
                if(response.optInt("retCode",-1)!=0)throw new IOException("星河搜索暂不可用");JSONObject data=response.getJSONObject("data");JSONArray rows=data.getJSONArray("bookList");
                for(JSONObject row:objects(rows)){JSONObject item=normalize(row);items.put(item.getString("series_id"),item);}total=data.optInt("totalSize");more=index*10<total&&rows.length()>0;
            }
            return new Page(new ArrayList<>(items.values()),more,total);
        }
        public JSONObject detail(String id)throws Exception{
            JSONObject data=page("/drama/"+numeric(id));JSONObject item=normalize(data.getJSONObject("bookInfoVo"));
            if(!id.equals(item.optString("source_item_id")))throw new IOException("来源返回的剧目不匹配");
            JSONArray ids=new JSONArray(),names=new JSONArray();
            for(JSONObject chapter:objects(portal.chapters(id,item.optInt("episode_cnt")))){ids.put(chapter.getString("chapterId"));names.put(chapter.optString("chapterName","第 "+chapter.optInt("chapterIndex")+" 集"));}
            item.put("vid_list",ids).put("resolve_on_play",true).put("accessible_episode_cnt",ids.length())
                .put("episode_names",names).put("play_referer",ORIGIN+"/");return new JSONObject().put("seriesDetail",item);
        }
    }
}
