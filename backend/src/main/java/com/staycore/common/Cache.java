package com.staycore.common;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.time.*;
import org.springframework.stereotype.Service;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Supplier;

@Service
public class Cache {
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    public Cache(StringRedisTemplate redis,ObjectMapper json){this.redis=redis;this.json=json;}
    public String read(String key){
        try{return redis.opsForValue().get(key);}catch(Exception ignored){return null;}
    }
    public void after(Runnable work){
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){
                try{work.run();}catch(Exception ex){org.slf4j.LoggerFactory.getLogger(Cache.class).warn("Cache update failed");}
            }
        });
    }
    public void put(String key,String value,long seconds){
        redis.opsForValue().set(key,value,Duration.ofSeconds(seconds));
    }
    public void changed(){after(()->redis.opsForValue().set("catalog:epoch",UUID.randomUUID().toString()));}
    // Each search depends on every occupied night, excluding checkout.
    // A shared Redis version makes committed changes visible to every replica.
    private static List<String> nights(LocalDate start,LocalDate end){
        return start.datesUntil(end).map(d->"availability:night:"+d).toList();
    }

    public void datesChanged(LocalDate start,LocalDate end){
        after(()->{
            Map<String,String> versions=new LinkedHashMap<>();
            String version=UUID.randomUUID().toString();
            for(String night:nights(start,end))versions.put(night,version);
            // One atomic MSET, even for multi-night bookings. Keys are shared per date.
            redis.opsForValue().multiSet(versions);
        });
    }

    public Object availability(LocalDate start,LocalDate end,String query,Supplier<Object> loader){
        var keys=new ArrayList<>(nights(start,end));
        keys.add("catalog:epoch"); // Admin price, maintenance and room edits remain global.
        List<String> versions;
        try {
            versions=redis.opsForValue().multiGet(keys);
        } catch(org.springframework.dao.DataAccessException unavailable){
            return loader.get();
        }
        if(versions==null||versions.size()!=keys.size())return loader.get();
        // Never reuse a cached entry if Redis evicted its version key.
        for(int i=0;i<keys.size();i++){
            if(versions.get(i)!=null)continue;
            try{
                redis.opsForValue().setIfAbsent(keys.get(i),UUID.randomUUID().toString());
            }catch(org.springframework.dao.DataAccessException ignored){}
            return loader.get();
        }
        return load("availability:v2:"+hash(query+"|"+versions),30,loader);
    }

    public void hold(UUID id,long seconds){
        after(()->{if(seconds>0)put("hold:"+id,"pending",seconds);else redis.delete("hold:"+id);});
    }
    public Object cached(String query,int ttl,Supplier<Object> loader){
        String key="catalog:"+read("catalog:epoch")+":"+hash(query);
        return load(key,ttl,loader);
    }
    private Object load(String key,int ttl,Supplier<Object> loader){
        String hit=read(key);
        if(hit!=null)try{return json.readTree(hit);}catch(Exception ignored){}
        Object result=loader.get();
        try{put(key,json.writeValueAsString(result),ttl+new Random().nextInt(4));}catch(Exception ignored){}
        return result;
    }
}
