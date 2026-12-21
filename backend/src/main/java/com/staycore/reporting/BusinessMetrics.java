package com.staycore.reporting;

import com.staycore.common.Db;
import io.micrometer.core.instrument.*;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BusinessMetrics {
    private final Db db;
    private final AtomicLong pending;
    private final AtomicLong delayed;
    public BusinessMetrics(Db db,MeterRegistry registry){
        this.db=db;
        pending=registry.gauge("staycore.holds.active",new AtomicLong());
        delayed=registry.gauge("staycore.outbox.overdue",new AtomicLong());
    }
    @Scheduled(fixedDelay=30000)
    public void sample(){
        var data=db.one("""
            select (select count(*) from room_allocations where active and hold_expires_at>now()) pending,
            (select count(*) from outbox_events where sent_at is null and due<now()-interval '30 seconds') delayed
            """);
        pending.set((Long)data.get("pending"));
        delayed.set((Long)data.get("delayed"));
    }
}
