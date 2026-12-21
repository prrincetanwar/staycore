package com.staycore.room;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.math.BigDecimal;
import java.time.*;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
@Transactional
public class Inventory {
    private final Db db;
    private final Cache cache;
    private final TypeRepository types;
    private final TypeMapper mapper;
    private final ZoneId zone;
    public Inventory(Db db,Cache cache,TypeRepository types,TypeMapper mapper,
                     @org.springframework.beans.factory.annotation.Value("${app.zone}") String zone){
        this.db=db;this.cache=cache;this.types=types;this.mapper=mapper;this.zone=ZoneId.of(zone);
    }
    public List<TypeMapper.View> types(){return types.findByActiveTrueOrderByBasePrice().stream().map(mapper::view).toList();}
    private RoomType type(UUID id){return types.findById(id).filter(t->t.active).orElseThrow(()->fail(404,"TYPE_NOT_FOUND"));}
    public TypeMapper.View get(UUID id){return mapper.view(type(id));}
    public TypeMapper.View save(UUID id,TypeMapper.Input input){
        RoomType type=id==null?new RoomType():type(id);
        if(input==null) {
            require(db.list("select id from rooms where room_type_id=? and operational_status='ACTIVE'",id).isEmpty(),"TYPE_IN_USE");
            type.active=false;
        } else {
            require(type.version==input.version(),"STALE_VERSION");
            mapper.copy(input,type);
        }
        types.saveAndFlush(type);
        db.audit("SAVE","ROOM_TYPE",type.id);
        cache.changed();
        return mapper.view(type);
    }
    public record Search(@NotNull LocalDate checkIn,@NotNull LocalDate checkOut,Integer guests,UUID roomTypeId,
        BigDecimal minPrice,BigDecimal maxPrice,String amenities,Integer page,Integer size,String sort){}
    public void dates(LocalDate start,LocalDate end){
        LocalDate today=LocalDate.now(zone);
        if(start.isBefore(today)||start.isAfter(today.plusDays(365))||!end.isAfter(start)||end.isAfter(start.plusDays(30)))
            throw fail(400,"INVALID_DATES");
    }
    // A cache hit should not occupy a Hikari connection. Misses use one SQL statement.
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public Object search(Search s,UUID room){
        dates(s.checkIn,s.checkOut);
        int guests=s.guests==null?1:s.guests;
        if(guests<1)throw fail(400,"INVALID_CAPACITY");
        int size=s.size==null?20:limit(s.size);
        String order="price,desc".equals(s.sort)?"desc":"asc";
        return cache.availability(s.checkIn,s.checkOut,"search"+room+s,()->db.list("""
            select c.*,p.stay_total,p.average_price from catalog c
            cross join lateral (
              select sum(n) stay_total,round(avg(n),2) average_price from
               (select nightly(c.room_type_id,c.price,?::date+i) n from generate_series(0,?::date-?::date-1)i) d
            ) p where c.capacity>=? and c.room_type_id=coalesce(?::uuid,c.room_type_id)
            and c.id=coalesce(?::uuid,c.id) and p.average_price between coalesce(?,0) and coalesce(?,999999999999)
            and string_to_array(coalesce(c.amenities,''),',') @> string_to_array(coalesce(?,''),',')
            and not exists(select from room_allocations a where a.room_id=c.id and a.active
              and a.stay_range && daterange(?,?,'[)') and (a.hold_expires_at is null or a.hold_expires_at>now()))
            order by p.average_price
            """+order+",c.id limit ? offset ?",s.checkIn,s.checkOut,s.checkIn,guests,s.roomTypeId,room,s.minPrice,s.maxPrice,
            s.amenities,s.checkIn,s.checkOut,size,offset(s.page==null?0:s.page,size)));
    }
    // A cache hit should not occupy a Hikari connection. Misses use one SQL statement.
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public Object catalog(UUID id,int page,int size){
        if(id==null)return cache.cached("rooms"+page+"/"+size,1800,()->db.list("select * from catalog order by room_number limit ? offset ?",limit(size),offset(page,size)));
        return cache.cached("room"+id,1800,()->{
            var row=db.one("select * from catalog where id=?",id);
            row.put("images",db.list("select * from room_images where room_id=? order by display_order",id));
            return row;
        });
    }
    public record Room(@NotBlank String roomNumber,@NotNull UUID roomTypeId,int floor,@Positive BigDecimal priceOverride,long version){}
    public record Block(@NotNull LocalDate start,@NotNull LocalDate end,@NotBlank String reason){}
    public record Amenity(@NotBlank @Pattern(regexp="[^,]+") String name,String description){}
    public record Image(@NotBlank @Pattern(regexp="https://.+") String url,int displayOrder){}
    public Object room(UUID id,Room r){
        if(id==null) id=db.id("insert into rooms(room_number,room_type_id,floor,price_override) values(?,?,?,?) returning id",
            r.roomNumber,r.roomTypeId,r.floor,r.priceOverride);
        else {
            free(id);
            require(db.update("update rooms set room_number=?,room_type_id=?,floor=?,price_override=?,version=version+1 where id=? and version=?",
                r.roomNumber,r.roomTypeId,r.floor,r.priceOverride,id,r.version)==1,"STALE_VERSION");
        }
        return changed(id);
    }
    private void free(UUID id){
        db.one("select id from rooms where id=? for update",id);
        require(db.list("select id from room_allocations where room_id=? and active and allocation_type='BOOKING'",id).isEmpty(),"ROOM_IN_USE");
    }
    private Object changed(UUID id){
        cache.changed();db.audit("UPDATE","ROOM",id);
        return db.one("select * from rooms where id=?",id);
    }
    public Object status(UUID id,String value,boolean cleaning){
        if(!cleaning) free(id);
        db.update("update rooms set "+(cleaning?"housekeeping_status":"operational_status")+"=?,version=version+1 where id=?",value,id);
        return changed(id);
    }
    public Object amenities(){return db.list("select * from amenities order by name");}
    public Object amenity(UUID id,Amenity a){
        if(id==null)id=db.id("insert into amenities(name,description) values(?,?) returning id",a.name,a.description);
        else if(a==null)db.update("delete from amenities where id=?",id);
        else db.update("update amenities set name=?,description=? where id=?",a.name,a.description,id);
        cache.changed();db.audit("SAVE","AMENITY",id);
        return amenities();
    }
    public Object assign(UUID id,List<UUID> ids){
        db.one("select id from rooms where id=? for update",id);
        db.update("delete from room_amenities where room_id=?",id);
        for(UUID item:ids)db.update("insert into room_amenities values(?,?)",id,item);
        return changed(id);
    }
    public Object image(UUID id,UUID image,Image i){
        if(image==null)db.update("insert into room_images(room_id,image_url,display_order) values(?,?,?)",id,i.url,i.displayOrder);
        else db.update("delete from room_images where id=? and room_id=?",image,id);
        return changed(id);
    }
    public Object block(UUID room,UUID id,Block b){
        if(id==null){
            UUID allocation=db.id("insert into room_allocations(room_id,start_date,end_date,allocation_type) values(?,?,?,'MAINTENANCE') returning id",room,b.start,b.end);
            id=db.id("insert into maintenance_blocks(allocation_id,reason,created_by) values(?,?,?) returning id",allocation,b.reason,actor());
        }else{
            UUID allocation=db.id("update maintenance_blocks set reason=? where id=? and completed_at is null returning allocation_id",b.reason,id);
            db.update("update room_allocations set start_date=?,end_date=? where id=?",b.start,b.end,allocation);
        }
        cache.changed();db.audit("SAVE","MAINTENANCE",id);
        return Map.of("id",id);
    }
    public void finish(UUID id,String outcome){
        UUID a=db.id("update maintenance_blocks set completed_at=now(),outcome=? where id=? and completed_at is null returning allocation_id",outcome,id);
        db.update("update room_allocations set active=false,released_at=now() where id=?",a);
        cache.changed();db.audit(outcome,"MAINTENANCE",id);
    }
    public Object calendar(UUID room,boolean maintenance){
        return db.list("""
            select m.id,a.room_id,a.start_date,a.end_date,a.allocation_type,m.reason from room_allocations a
            left join maintenance_blocks m on m.allocation_id=a.id where a.active and a.room_id=coalesce(?::uuid,a.room_id)
            and (not ? or m.id is not null) order by a.start_date
            """,room,maintenance);
    }
}
