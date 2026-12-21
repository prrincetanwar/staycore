package com.staycore.pricing;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.math.BigDecimal;
import java.time.*;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import com.staycore.room.Inventory;
import java.math.RoundingMode;

@Service
public class Quotes {
    private final Db db;
    private final Inventory inventory;
    public Quotes(Db db,Inventory inventory){this.db=db;this.inventory=inventory;}
    public record Request(@NotNull UUID roomId,@NotNull LocalDate checkIn,@NotNull LocalDate checkOut,
        @Positive int guests,String coupon,BigDecimal expectedTotal){}
    public record Quote(BigDecimal subtotal,BigDecimal discount,BigDecimal tax,BigDecimal total,UUID couponId,
        List<Map<String,Object>> nights){}
    private BigDecimal percent(BigDecimal sum,BigDecimal rate){
        return sum.multiply(rate).movePointLeft(2).setScale(2,RoundingMode.HALF_UP);
    }
    public Quote calculate(Request r,UUID guest,boolean reserve){
        inventory.dates(r.checkIn,r.checkOut);
        var nights=db.list("""
            select ?::date+i as night,nightly(c.room_type_id,c.price,?::date+i) as rate
            from catalog c cross join generate_series(0,?::date-?::date-1)i where c.id=? and capacity>=? order by i
            """,r.checkIn,r.checkIn,r.checkOut,r.checkIn,r.roomId,r.guests);
        require(!nights.isEmpty(),"ROOM_UNAVAILABLE");
        var subtotal=nights.stream().map(n->(BigDecimal)n.get("rate")).reduce(BigDecimal.ZERO,BigDecimal::add);
        UUID couponId=null;
        BigDecimal discount=BigDecimal.ZERO;
        if(r.coupon!=null&&!r.coupon.isBlank()){
            var c=db.one("""
                select * from coupons where active and code=upper(?) and valid_from<=now() and valid_until>now()
                and min_booking_amount<=?
                """+(reserve?" for update":""),r.coupon,subtotal);
            couponId=(UUID)c.get("id");
            var counts=db.one("select count(*) n,count(*) filter(where user_id=?) mine from coupon_redemptions where active and coupon_id=?",guest,couponId);
            require((long)counts.get("n")<(int)c.get("usage_limit")&&(long)counts.get("mine")<(int)c.get("per_user_limit"),"COUPON_LIMIT");
            BigDecimal value=(BigDecimal)c.get("discount_value");
            discount=("FIXED".equals(c.get("discount_type"))?value:percent(subtotal,value)).min((BigDecimal)c.get("max_discount"));
            require(discount.compareTo(subtotal)<0,"INVALID_DISCOUNT");
        }
        BigDecimal rate=(BigDecimal)db.one("select coalesce(sum(rate),0) rate from tax_rules where active and valid_from<=? and valid_until>?",r.checkIn,r.checkIn).get("rate");
        var tax=percent(subtotal.subtract(discount),rate);
        var total=subtotal.subtract(discount).add(tax);
        if(reserve && r.expectedTotal!=null)require(total.compareTo(r.expectedTotal)==0,"PRICE_CHANGED");
        return new Quote(subtotal,discount,tax,total,couponId,nights);
    }
}
