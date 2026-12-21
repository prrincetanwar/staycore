package com.staycore.pricing;

import com.staycore.common.*;
import java.util.*;
import java.math.BigDecimal;
import java.time.*;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
@Transactional
public class Rules {
    private final Db db;
    private final Cache cache;
    public Rules(Db db,Cache cache){this.db=db;this.cache=cache;}
    public Object usage(UUID id){return db.list("select * from coupon_redemptions where coupon_id=?",id);}

    public record Rule(@NotNull UUID roomTypeId,@NotNull String name,@NotNull LocalDate startDate,@NotNull LocalDate endDate,@NotNull Boolean weekendOnly,@NotNull String adjustmentType,@NotNull BigDecimal adjustmentValue,@NotNull Integer priority){}
    public Object listRule(UUID id){
        return id==null?db.list("select * from pricing_rules where active order by id"):db.one("select * from pricing_rules where id=?",id);
    }
    public Object saveRule(UUID id,Rule v){
        if(id==null) id=db.id("insert into pricing_rules(room_type_id,name,start_date,end_date,weekend_only,adjustment_type,adjustment_value,priority) values(?,?,?,?,?,?,?,?) returning id",
            v.roomTypeId,v.name,v.startDate,v.endDate,v.weekendOnly,v.adjustmentType,v.adjustmentValue,v.priority);
        else if(v==null)db.update("update pricing_rules set active=false where id=?",id);
        else db.update("update pricing_rules set room_type_id=?,name=?,start_date=?,end_date=?,weekend_only=?,adjustment_type=?,adjustment_value=?,priority=? where id=?",
            v.roomTypeId,v.name,v.startDate,v.endDate,v.weekendOnly,v.adjustmentType,v.adjustmentValue,v.priority,id);
        db.audit("SAVE","Rule",id);
        cache.changed();
        return listRule(id);
    }

    public record Tax(@NotNull String name,@NotNull BigDecimal rate,@NotNull LocalDate validFrom,@NotNull LocalDate validUntil){}
    public Object listTax(UUID id){
        return id==null?db.list("select * from tax_rules where active order by id"):db.one("select * from tax_rules where id=?",id);
    }
    public Object saveTax(UUID id,Tax v){
        if(id==null) id=db.id("insert into tax_rules(name,rate,valid_from,valid_until) values(?,?,?,?) returning id",
            v.name,v.rate,v.validFrom,v.validUntil);
        else if(v==null)db.update("update tax_rules set active=false where id=?",id);
        else db.update("update tax_rules set name=?,rate=?,valid_from=?,valid_until=? where id=?",
            v.name,v.rate,v.validFrom,v.validUntil,id);
        db.audit("SAVE","Tax",id);
        cache.changed();
        return listTax(id);
    }

    public record Coupon(@NotNull String code,@NotNull String discountType,@NotNull BigDecimal discountValue,@NotNull BigDecimal maxDiscount,@NotNull BigDecimal minBookingAmount,@NotNull Integer usageLimit,@NotNull Integer perUserLimit,@NotNull OffsetDateTime validFrom,@NotNull OffsetDateTime validUntil){}
    public Object listCoupon(UUID id){
        return id==null?db.list("select * from coupons where active order by id"):db.one("select * from coupons where id=?",id);
    }
    public Object saveCoupon(UUID id,Coupon v){
        if(id==null) id=db.id("insert into coupons(code,discount_type,discount_value,max_discount,min_booking_amount,usage_limit,per_user_limit,valid_from,valid_until) values(?,?,?,?,?,?,?,?,?) returning id",
            v.code,v.discountType,v.discountValue,v.maxDiscount,v.minBookingAmount,v.usageLimit,v.perUserLimit,v.validFrom,v.validUntil);
        else if(v==null)db.update("update coupons set active=false where id=?",id);
        else db.update("update coupons set code=?,discount_type=?,discount_value=?,max_discount=?,min_booking_amount=?,usage_limit=?,per_user_limit=?,valid_from=?,valid_until=? where id=?",
            v.code,v.discountType,v.discountValue,v.maxDiscount,v.minBookingAmount,v.usageLimit,v.perUserLimit,v.validFrom,v.validUntil,id);
        db.audit("SAVE","Coupon",id);
        cache.changed();
        return listCoupon(id);
    }
}
