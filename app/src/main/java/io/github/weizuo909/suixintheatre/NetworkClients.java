package io.github.weizuo909.suixintheatre;

import okhttp3.*;
import java.util.concurrent.TimeUnit;

final class NetworkClients {
    static OkHttpClient client(int max,int perHost){
        Dispatcher d=new Dispatcher();d.setMaxRequests(max);d.setMaxRequestsPerHost(perHost);
        return new OkHttpClient.Builder().dispatcher(d).connectTimeout(8,TimeUnit.SECONDS)
            .readTimeout(12,TimeUnit.SECONDS).callTimeout(24,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build();
    }
    static final String USER_AGENT = "SuixinTheatre/1.8";
    static final OkHttpClient IMAGES=client(3,2).newBuilder().followRedirects(true).build();
    static final OkHttpClient MEDIA=client(6,4).newBuilder().callTimeout(0,TimeUnit.SECONDS).followRedirects(true).build();

}
