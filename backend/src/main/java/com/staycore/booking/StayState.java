package com.staycore.booking;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;

@Service
@Transactional
public class StayState {
    private final Db db;
    private final Cache cache;
    public StayState(Db db,Cache cache){this.db=db;this.cache=cache;}
    public Map<String,Object> lock(UUID id){
        // Every lifecycle writer takes booking before allocation, including webhook and reaper.
        db.one("select id from bookings where id=? for update",id);
        db.one("select id from room_allocations where id=(select allocation_id from bookings where id=?) for update",id);
        return read(id);
    }
    public Map<String,Object> read(UUID id){
        var s=db.one("""
            select s.*,policy->>'full' full_hours,policy->>'half' half_hours,
            coalesce(hold_expires_at<=clock_timestamp(),false) expired from stays s where s.id=?
            """,id);
        s.remove("policy");
        return s;
    }
    public void transition(Map<String,Object> s,String next,String reason){
        UUID id=(UUID)s.get("id"),allocation=(UUID)s.get("allocation_id");
        String old=(String)s.get("status");
        require(Policy.allowed(old,next),"INVALID_TRANSITION");
        db.update("""
            update bookings set status=?,cancellation_reason=?,
            checked_in_at=case when ?='CHECKED_IN' then now() else checked_in_at end,
            checked_out_at=case when ?='CHECKED_OUT' then now() else checked_out_at end,
            cancelled_at=case when ?='CANCELLED' then now() else cancelled_at end where id=?
            """,next,reason,next,next,next,id);
        if(next.equals("CANCELLED")||next.equals("CHECKED_OUT")){
            db.update("update room_allocations set active=false,hold_expires_at=null,released_at=now() where id=?",allocation);
            if(next.equals("CANCELLED")){
                db.update("update coupon_redemptions set active=false where booking_id=?",id);
                db.mail((UUID)s.get("guest_id"),"Booking cancelled",s.get("booking_reference")+" · "+reason,null);
            }else db.update("update rooms set housekeeping_status='DIRTY' where id=?",s.get("room_id"));
        }
        if(next.equals("CONFIRMED")){
            require(!Boolean.TRUE.equals(s.get("expired")),"EXPIRED");
            db.update("update room_allocations set hold_expires_at=null where id=?",allocation);
            db.mail((UUID)s.get("guest_id"),"Reservation confirmed","Reference "+s.get("booking_reference")+" from "+s.get("start_date")+" to "+s.get("end_date"),null);
            db.emit("REMINDER",id);
            db.update("update outbox_events set due=((?::date+time '14:00') at time zone ?) - interval '24 hours' where kind='REMINDER' and resource_id=?",
                s.get("start_date"),zone,id);
        }
        db.update("insert into booking_history(booking_id,previous_status,new_status,changed_by) values(?,?,?,?)",id,old,next,actor());
        db.audit(next,"BOOKING",id);
        cache.hold(allocation,0);
        cache.datesChanged(((java.sql.Date)s.get("start_date")).toLocalDate(),
            ((java.sql.Date)s.get("end_date")).toLocalDate());
    }
    @org.springframework.beans.factory.annotation.Value("${app.zone}") String zone;

    @Scheduled(fixedDelay=10000)
    public void reap(){
        var rows=db.list("""
            select b.id from bookings b join room_allocations a on b.allocation_id=a.id
            where b.status='PENDING' and a.active and a.hold_expires_at<=clock_timestamp()
            order by b.id limit 100 for update of b skip locked
            """);
        for(var r:rows)expire((UUID)r.get("id"));
    }
    public void expire(UUID id){
        var s=lock(id);
        if("PENDING".equals(s.get("status"))&&Boolean.TRUE.equals(s.get("expired")))transition(s,"CANCELLED","HOLD_EXPIRED");
    }
}
