package com.staycore.reporting;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.*;
@Service
@Transactional(readOnly=true)
public class Reports {
    private final Db db;
    private final Cache cache;
    @org.springframework.beans.factory.annotation.Value("${app.zone}") String zone;
    public Reports(Db db,Cache cache){this.db=db;this.cache=cache;}
    public Object summary(){
        return cache.cached("summary",60,()->db.one("""
            select (select count(*) from rooms where operational_status='ACTIVE') rooms,
            count(*) filter(where status='CONFIRMED') confirmed,count(*) filter(where status='CHECKED_IN') occupied,
            count(*) filter(where status='PENDING') pending,
            (select coalesce(sum(amount),0) from payments where paid_at is not null)-
            (select coalesce(sum(amount),0) from refunds where completed_at is not null) net_inr
            from bookings
            """));
    }
    private static final String MONEY="""
        select to_char(d at time zone ?,'YYYY-MM') as month,sum(capture) captured,sum(refund) refunded,
        sum(capture-refund) net_inr from (
          select paid_at d,amount capture,0 refund from payments where paid_at is not null
          union all select completed_at,0,amount from refunds where completed_at is not null
        ) m group by 1 order by 1 desc
        """;
    public List<Map<String,Object>> revenue(){return db.list(MONEY,zone);}
    public ResponseEntity<String> csv(){
        var s=new StringBuilder("month,captured,refunded,net_inr\n");
        revenue().forEach(r->s.append(r.get("month")).append(',').append(r.get("captured")).append(',')
            .append(r.get("refunded")).append(',').append(r.get("net_inr")).append('\n'));
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=collections.csv")
            .contentType(MediaType.parseMediaType("text/csv")).body(s.toString());
    }
    public Object report(String report){
        return switch(report){
            case "occupancy" -> db.list("""
                with days as (select (now() at time zone ?::text)::date-i d from generate_series(0,29)i),
                counts as (select d,
                (select count(*) from rooms r where operational_status='ACTIVE' and not exists
                 (select 1 from maintenance_blocks m join room_allocations a on a.id=m.allocation_id
                  where a.room_id=r.id and a.stay_range @> d and m.outcome is distinct from 'CANCEL')) sellable,
                (select count(distinct room_id) from stays where checked_in_at is not null and
                 (checked_in_at at time zone ?::text)::date<=d and d<coalesce((checked_out_at at time zone ?::text)::date,end_date)) occupied,
                (select count(*) from stays where status in ('CONFIRMED','CHECKED_IN','CHECKED_OUT')
                  and start_date<=d and d<end_date) reserved from days)
                select *,round(occupied*100.0/nullif(sellable,0),2) occupancy_pct from counts order by d desc
                """,zone,zone,zone);
            case "revenue" -> revenue();
            case "top-room-types" -> db.list("""
                select t.name,count(*) bookings,sum(s.end_date-s.start_date) nights from stays s
                join room_types t on t.id=s.room_type_id where s.status in ('CONFIRMED','CHECKED_IN','CHECKED_OUT')
                group by t.name order by nights desc
                """);
            case "bookings" -> db.list("select status,count(*) bookings from bookings group by status");
            case "cancellations" -> db.list("select cancellation_reason,count(*) cancellations from bookings where status='CANCELLED' group by 1");
            case "refunds" -> db.list("select status,count(*) refunds,sum(amount) total from refunds group by status");
            case "payment-summary" -> db.list("select status,count(*) payments,sum(amount) total from payments group by status");
            default -> throw fail(404,"UNKNOWN_REPORT");
        };
    }
}
