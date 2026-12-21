package com.staycore.notification;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
@Transactional
public class Inbox {
    private final Db db;
    public Inbox(Db db){this.db=db;}
    public Object mine(int page){return db.list("""
        select id,subject,body,created_at,read_at from notifications where user_id=? and subject<>'Password reset'
        order by created_at desc limit 30 offset ?
        """,actor(),offset(page,30));}
    public Object count(){return db.one("select count(*) unread from notifications where user_id=? and read_at is null and subject<>'Password reset'",actor());}
    public void read(UUID id){db.update("update notifications set read_at=now() where user_id=? and id=coalesce(?::uuid,id)",actor(),id);}
    public Object failed(){return db.list("select id,subject,created_at from notifications where sent_at is null and created_at<now()-interval '5 minutes' order by created_at limit 100");}
    public void retry(UUID id){
        db.update("update outbox_events set sent_at=null,due=now() where kind='MAIL' and resource_id=? and not exists(select 1 from processed_events p where p.id=outbox_events.id)",id);
        db.audit("RETRY","MAIL",id);
    }
}
