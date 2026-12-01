package io.github.weizuo909.suixintheatre;

import okhttp3.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

final class NetworkClients {
    static final String USER_AGENT = WebCatalog.UA;
    static OkHttpClient client(int max,int perHost){
        Dispatcher d=new Dispatcher();d.setMaxRequests(max);d.setMaxRequestsPerHost(perHost);
        return new OkHttpClient.Builder().dispatcher(d).connectTimeout(8,TimeUnit.SECONDS)
            .readTimeout(12,TimeUnit.SECONDS).callTimeout(24,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build();
    }
    static final OkHttpClient CATALOG=client(6,3).newBuilder().followRedirects(true).build();
    static final OkHttpClient IMAGES=client(3,2).newBuilder().followRedirects(true).build();
    static final OkHttpClient MEDIA=client(6,4).newBuilder().callTimeout(0,TimeUnit.SECONDS).followRedirects(true).build();
    static byte[] bytes(String url,String body,String referer,Map<String,String> headers,int max)throws IOException{
        if(!url.startsWith("https://"))throw new IOException("来源未提供安全连接");
        Request.Builder b=new Request.Builder().url(url).header("User-Agent",WebCatalog.UA).header("Referer",referer);
        for(Map.Entry<String,String> e:headers.entrySet())b.header(e.getKey(),e.getValue());
        if(body!=null)b.post(RequestBody.create(body,MediaType.get("application/json; charset=utf-8")));
        Call call=CATALOG.newCall(b.build());RequestScope token=RequestScope.CURRENT.get();if(token!=null)token.add(call);
        try(Response response=call.execute()){
            if(!response.isSuccessful()||response.body()==null)throw new IOException("来源返回 HTTP "+response.code());
            if(response.body().contentLength()>max)throw new IOException("来源响应过大");
            try(InputStream in=response.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] block=new byte[16384];int n;
                while((n=in.read(block))!=-1){
                    if(token!=null)token.check();
                    if(out.size()+n>max)throw new IOException("来源响应过大");out.write(block,0,n);
                }
                return out.toByteArray();
            }
        }finally{if(token!=null)token.remove(call);}
    }
}
