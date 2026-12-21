package com.staycore.booking;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.math.BigDecimal;
import java.time.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.staycore.pricing.Quotes;
import com.staycore.pricing.Quotes.Request;
import org.springframework.beans.factory.annotation.Value;

@Service
@Transactional
public class Reservations {
    private final Db db;
    private final StayState state;
    private final Quotes quotes;
    private final Once once;
    private final Cache cache;
    @Value("${app.hold-minutes}") int minutes;
    @Value("${app.zone}") String zone;
    @Value("${FULL_REFUND_HOURS:48}") int full;
    @Value("${HALF_REFUND_HOURS:24}") int half;
    public Reservations(Db db,StayState state,Quotes quotes,Once once,Cache cache){
        this.db=db;this.state=state;this.quotes=quotes;this.once=once;this.cache=cache;
    }
    public Object quote(Request r){return quotes.calculate(r,actor(),false);}
    public Object create(Request r,String key,UUID guest){
        if(!actor().equals(guest)&&!staff())throw fail(403,"FORBIDDEN");
        return once.run("booking",key,List.of(r,guest),()->reserve(r,guest));
    }
    private Object reserve(Request r,UUID guest){
        db.one("select id from users where id=? and enabled",guest);
        // Queue writes per room to avoid GiST insertion deadlocks under contention.
        // The exclusion constraint still protects writes from other clients.
        db.one("select id from rooms where id=? for no key update",r.roomId());
        for(var row:db.list("""
            select b.id from bookings b join room_allocations a on b.allocation_id=a.id
            where a.room_id=? and a.active and a.stay_range && daterange(?,?,'[)')
            and a.hold_expires_at<=clock_timestamp() order by b.id
            """,r.roomId(),r.checkIn(),r.checkOut()))state.expire((UUID)row.get("id"));
        var q=quotes.calculate(r,guest,true);
        UUID a=db.id("""
            insert into room_allocations(room_id,start_date,end_date,allocation_type,hold_expires_at)
            values(?,?,?,'BOOKING',clock_timestamp()+?*interval '1 minute') returning id
            """,r.roomId(),r.checkIn(),r.checkOut(),minutes);
        UUID id=db.id("""
            insert into bookings(guest_id,created_by,allocation_id,guest_count,subtotal,discount_amount,tax_amount,total_amount,policy)
            values(?,?,?,?,?,?,?,?,jsonb_build_object('full',?::int,'half',?::int)) returning id
            """,guest,actor(),a,r.guests(),q.subtotal(),q.discount(),q.tax(),q.total(),full,half);
        for(var n:q.nights())db.update("insert into booking_nights values(?,?,?)",id,n.get("night"),n.get("rate"));
        if(q.couponId()!=null)db.update("insert into coupon_redemptions values(?,?,?,?,true)",id,q.couponId(),guest,q.discount());
        db.update("insert into booking_history(booking_id,new_status,changed_by) values(?,'PENDING',?)",id,actor());
        db.audit("CREATE","BOOKING",id);cache.hold(a,minutes*60L);
        cache.datesChanged(r.checkIn(),r.checkOut());
        return state.read(id);
    }
    public Map<String,Object> get(UUID id){
        var row=state.read(id);own(row.get("guest_id"));return row;
    }
    public Object reference(String ref){return get(db.id("select id from bookings where booking_reference=?",ref));}
    public Object history(UUID id){get(id);return db.list("select * from booking_history where booking_id=? order by id",id);}
    public Object list(UUID guest,String day,int page,int size){
        String filter=switch(day){
            case "arrival" -> "and start_date=? and status='CONFIRMED'";
            case "departure" -> "and end_date=? and status='CHECKED_IN'";
            default -> "and ?::date is not null";
        };
        return db.list("""
            select id,booking_reference,room_number,start_date,end_date,status,total_amount,guest_id,hold_expires_at
            from stays where guest_id=coalesce(?::uuid,guest_id)
            """+filter+" order by created_at desc,id limit ? offset ?",guest,LocalDate.now(ZoneId.of(zone)),limit(size),offset(page,size));
    }
    public Object preview(UUID id){return Map.of("refund",refund(get(id),false));}
    private BigDecimal refund(Map<String,Object> s,boolean hotel){
        if(!"CONFIRMED".equals(s.get("status")))return BigDecimal.ZERO;
        var amount=(BigDecimal)s.get("total_amount");
        var arrival=((java.sql.Date)s.get("start_date")).toLocalDate().atTime(14,0).atZone(ZoneId.of(zone));
        return hotel?amount:new Policy(Integer.parseInt((String)s.get("full_hours")),Integer.parseInt((String)s.get("half_hours")))
            .refund(amount,Instant.now(),arrival.toInstant());
    }
    public Object cancel(UUID id,String reason,boolean hotel,String key){
        if(hotel&&!staff())throw fail(403,"FORBIDDEN");
        return once.run("cancel:"+id,key,List.of(reason,hotel),()->{
            var s=state.lock(id);own(s.get("guest_id"));
            var amount=refund(s,hotel);
            state.transition(s,"CANCELLED",reason);
            if(amount.signum()>0){
                UUID payment=db.id("select id from payments where booking_id=? and purpose='ROOM' and paid_at is not null for update",id);
                var remaining=(BigDecimal)db.one("select ?::numeric-coalesce(sum(amount),0) remaining from refunds where payment_id=?",amount,payment).get("remaining");
                if(remaining.signum()>0)db.emit("REFUND",db.id("insert into refunds(payment_id,amount,reason) values(?,?,?) returning id",payment,remaining,reason));
            }
            return get(id);
        });
    }
    public Object move(UUID id,boolean arrival,String key){
        return once.run("move:"+id,key,arrival,()->{
            var s=state.lock(id);
            if(arrival){
                var now=ZonedDateTime.now(ZoneId.of(zone));
                var start=((java.sql.Date)s.get("start_date")).toLocalDate();
                var end=((java.sql.Date)s.get("end_date")).toLocalDate();
                require(!now.toLocalDateTime().isBefore(start.atTime(14,0)) && now.toLocalDate().isBefore(end),"OUTSIDE_STAY");
                var room=db.one("select housekeeping_status from rooms where id=? for update",s.get("room_id"));
                require("CLEAN".equals(room.get("housekeeping_status")),"ROOM_DIRTY");
                require(db.list("select id from stays where room_id=? and status='CHECKED_IN'",s.get("room_id")).isEmpty(),"OCCUPIED");
            }else{
                require(((BigDecimal)db.one("select balance from bills where id=?",id).get("balance")).signum()==0,"UNSETTLED");
                db.emit("INVOICE",id);
            }
            state.transition(s,arrival?"CHECKED_IN":"CHECKED_OUT",null);
            return get(id);
        });
    }
}
