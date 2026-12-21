package com.staycore.audit;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.stereotype.Service;
@Service
public class Audit {
    private final Db db;
    public Audit(Db db){this.db=db;}
    public Object one(long id){return db.one("select * from audit_logs where id=?",id);}
    public Object list(UUID user,String type,UUID entity,int page){
        return db.list("""
            select * from audit_logs where (?::uuid is null or actor_id=?) and (?::text is null or entity_type=?)
            and (?::uuid is null or entity_id=?) order by id desc limit 50 offset ?
            """,user,user,type,type,entity,entity,offset(page,50));
    }
}
