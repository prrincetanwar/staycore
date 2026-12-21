package com.staycore.payment;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.math.BigDecimal;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.staycore.booking.StayState;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@Transactional
public class Payments {
    private final Db db;
    private final StayState state;
    private final Once once;
    private final ObjectMapper json;
    @org.springframework.beans.factory.annotation.Value("${app.webhook}") String secret;
    public Payments(Db db,StayState state,Once once,ObjectMapper json){
        this.db=db;this.state=state;this.once=once;this.json=json;
    }
    public record Event(UUID eventId,UUID paymentId,boolean success,BigDecimal amount){}
    public record Refund(@NotNull @Positive @Digits(integer=12,fraction=2) BigDecimal amount,@NotBlank String reason){}
    public Object begin(UUID id,String key){
        return once.run("pay:"+id,key,id,()->{
            var s=state.lock(id);own(s.get("guest_id"));
            boolean room="PENDING".equals(s.get("status"));
            require((room&&!Boolean.TRUE.equals(s.get("expired")))||"CHECKED_IN".equals(s.get("status")),"NOT_PAYABLE");
            var amount=(BigDecimal)db.one("select balance from bills where id=?",id).get("balance");
            require(amount.signum()>0,"ALREADY_PAID");
            return db.one("insert into payments(booking_id,purpose,amount) values(?,?,?) returning *",id,room?"ROOM":"EXTRA",amount);
        });
    }
    public Map<String,Object> get(UUID id){
        var p=db.one("select p.*,b.guest_id from payments p join bookings b on p.booking_id=b.id where p.id=?",id);
        own(p.get("guest_id"));return p;
    }
    public Object list(UUID id){own(state.read(id).get("guest_id"));return db.list("select * from payments where booking_id=?",id);}
    public Object refunds(UUID id){get(id);return db.list("select * from refunds where payment_id=?",id);}
    public Object refund(UUID id){
        var row=db.one("select * from refunds where id=?",id);get((UUID)row.get("payment_id"));return row;
    }
    public Object request(UUID id,Refund r,String key){
        return once.run("refund:"+id,key,r,()->{
            var p=db.one("select * from payments where id=? for update",id);
            require(p.get("paid_at")!=null,"NOT_PAID");
            return queue(id,r.amount,r.reason);
        });
    }
    private UUID queue(UUID id,BigDecimal amount,String reason){
        BigDecimal remaining=(BigDecimal)db.one("""
            select amount-coalesce((select sum(amount) from refunds where payment_id=?),0) remaining from payments where id=?
            """,id,id).get("remaining");
        require(remaining.compareTo(amount)>=0,"EXCESS_REFUND");
        UUID refund=db.id("insert into refunds(payment_id,amount,reason) values(?,?,?) returning id",id,amount,reason);
        db.emit("REFUND",refund);db.audit("REQUEST","REFUND",refund);return refund;
    }
    public void completeRefund(UUID refund){
        UUID payment=db.id("select payment_id from refunds where id=?",refund);
        var p=db.one("select * from payments where id=? for update",payment);
        if(db.update("update refunds set status='SUCCESS',completed_at=now() where id=? and status='REQUESTED'",refund)==0)return;
        db.update("""
            update payments set status=case when amount=(select sum(amount) from refunds where payment_id=? and status='SUCCESS')
            then 'REFUNDED' else 'PARTIALLY_REFUNDED' end where id=?
            """,payment,payment);
        db.mail(db.id("select guest_id from bookings where id=?",p.get("booking_id")),"Mock refund completed","Refund "+refund,null);
    }
    private byte[] sign(byte[] body){
        try{
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return mac.doFinal(body);
        }catch(java.security.GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    public Object simulate(UUID id,boolean success){
        var p=get(id);
        try{
            byte[] body=json.writeValueAsBytes(new Event(UUID.randomUUID(),id,success,(BigDecimal)p.get("amount")));
            return webhook(body,HexFormat.of().formatHex(sign(body)));
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    public Object webhook(byte[] raw,String signature){
        if(!java.security.MessageDigest.isEqual(sign(raw),HexFormat.of().parseHex(signature)))throw fail(401,"BAD_SIGNATURE");
        Event event;
        try{event=json.readValue(raw,Event.class);}catch(java.io.IOException e){throw fail(400,"BAD_EVENT");}
        if(event==null||event.amount==null||event.paymentId==null||event.eventId==null)throw fail(400,"BAD_EVENT");
        UUID payment=event.paymentId;
        UUID booking=db.id("select booking_id from payments where id=?",payment);
        var s=state.lock(booking);
        var p=db.one("select * from payments where id=? for update",payment);
        require(event.amount.compareTo((BigDecimal)p.get("amount"))==0,"AMOUNT_MISMATCH");
        if(db.update("insert into webhook_events(provider_event_id,payment_id) values(?,?) on conflict do nothing",event.eventId,payment)==0
            || !"CREATED".equals(p.get("status")))return p;
        if(!event.success){
            db.update("update payments set status='FAILED' where id=?",payment);
        }else{
            db.update("update payments set status='SUCCESS',paid_at=clock_timestamp() where id=?",payment);
            if("ROOM".equals(p.get("purpose"))){
                // A captured late payment is a financial liability, never a license to rebook.
                if("PENDING".equals(s.get("status"))&&!Boolean.TRUE.equals(s.get("expired")))state.transition(s,"CONFIRMED",null);
                else{
                    if("PENDING".equals(s.get("status")))state.transition(s,"CANCELLED","HOLD_EXPIRED");
                    queue(payment,event.amount,"LATE_PAYMENT");
                }
            }
            db.mail((UUID)s.get("guest_id"),"Mock payment received","INR "+event.amount+" · "+payment,null);
        }
        db.audit("WEBHOOK","PAYMENT",payment);
        return db.one("select * from payments where id=?",payment);
    }
    public Object reconcile(UUID id){
        var p=get(id);
        return Map.of("payment",p,"events",db.list("select * from webhook_events where payment_id=?",id),"refunds",refunds(id));
    }
}
