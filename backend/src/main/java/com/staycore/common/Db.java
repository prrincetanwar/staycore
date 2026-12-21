package com.staycore.common;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class Db {
    private final JdbcTemplate jdbc;
    public Db(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    public int update(String sql,Object... args) { return jdbc.update(sql,args); }

    public List<Map<String,Object>> list(String sql,Object... args) {
        return jdbc.queryForList(sql,args);
    }

    public Map<String,Object> one(String sql,Object... args) {
        return jdbc.queryForMap(sql,args);
    }

    public UUID id(String sql,Object... args) {
        return jdbc.queryForObject(sql,UUID.class,args);
    }

    public void audit(String action,String type,UUID id) {
        update("insert into audit_logs(actor_id,action,entity_type,entity_id,correlation_id) values(?,?,?,?,?)",
            Access.actor(),action,type,id,org.slf4j.MDC.get("correlationId"));
    }

    public void emit(String kind,UUID id) {
        update("insert into outbox_events(kind,resource_id,correlation_id) values(?,?,?) on conflict do nothing",kind,id,org.slf4j.MDC.get("correlationId"));
    }

    public UUID mail(UUID user,String subject,String body,UUID attachment) {
        UUID id=id("insert into notifications(user_id,subject,body,attachment) values(?,?,?,?) returning id",
            user,subject,body,attachment);
        emit("MAIL",id);
        return id;
    }
}
