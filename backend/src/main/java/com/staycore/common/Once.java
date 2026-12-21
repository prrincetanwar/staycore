package com.staycore.common;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Supplier;

@Service
public class Once {
    private final Db db;
    private final Cache cache;
    private final ObjectMapper json;
    public Once(Db db,Cache cache,ObjectMapper json){this.db=db;this.cache=cache;this.json=json;}

    // The claim and result must commit with the booking or payment. A rollback frees the key.
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Object run(String op,String key,Object request,Supplier<Object> work) {
        if(!key.matches("[a-zA-Z0-9._:-]{1,150}")) throw fail(400,"BAD_KEY");
        String digest=hash(encode(request));
        String redis="idem:"+hash(actor()+"|"+op+"|"+key+"|"+digest);
        String saved=cache.read(redis);
        if(saved!=null)return decode(saved);
        int n=db.update("""
            insert into idempotency_records(user_id,operation,idempotency_key,request_hash)
            values(?,?,?,?) on conflict do nothing
            """,actor(),op,key,digest);
        if(n==0){
            var prior=db.one("select request_hash,response_body from idempotency_records where user_id=? and operation=? and idempotency_key=?",actor(),op,key);
            require(digest.equals(prior.get("request_hash")),"IDEMPOTENCY_CONFLICT");
            return decode((String)prior.get("response_body"));
        }
        String result=encode(work.get());
        db.update("update idempotency_records set response_body=? where user_id=? and operation=? and idempotency_key=?",result,actor(),op,key);
        cache.after(()->cache.put(redis,result,86400));
        return decode(result);
    }
    private String encode(Object obj){
        try{return json.writeValueAsString(obj);}catch(Exception e){throw new IllegalStateException(e);}
    }
    private Object decode(String s){
        try{return json.readTree(s);}catch(Exception e){throw new IllegalStateException(e);}
    }
}
