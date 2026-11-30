package io.github.weizuo909.suixintheatre;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.Future;
import okhttp3.Call;

/** Cancels the actual sockets and rejects results which race cancellation. */
final class RequestScope {
    static final ThreadLocal<RequestScope> CURRENT=new ThreadLocal<>();
    private final Set<Call> calls=new HashSet<>();
    private volatile boolean cancelled;
    private Future<?> future;
    synchronized void attach(Future<?> f){future=f;if(cancelled)f.cancel(true);}
    synchronized void add(Call c)throws IOException{check();calls.add(c);}
    synchronized void remove(Call c){calls.remove(c);}
    synchronized void cancel(){cancelled=true;for(Call c:calls)c.cancel();calls.clear();if(future!=null)future.cancel(true);}
    boolean cancelled(){return cancelled||Thread.currentThread().isInterrupted();}
    void check()throws IOException{if(cancelled())throw new IOException("请求已取消");}
}
