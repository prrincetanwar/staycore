insert into users(full_name,email,password_hash,role) select r,lower(r)||'@stay.test',crypt('DemoHotel!2027',gen_salt('bf',10)),r
 from unnest(array['ADMIN','RECEPTIONIST','GUEST']) as r;
insert into room_types(name,capacity,base_price,description) values
 ('Standard',2,2000,'A quiet room for two'),('Deluxe',3,3500,'Extra space and a reading corner'),
 ('Premium',4,5000,'A family room with a city view'),('Suite',5,8000,'Separate living and sleeping areas');
insert into rooms(room_number,room_type_id,floor) select (f*100+n)::text,id,f from
 (select id,row_number() over(order by base_price)::int f from room_types)t cross join generate_series(1,25)n;
insert into amenities(name) values('WiFi'),('AC'),('Breakfast');
insert into room_amenities select r.id,a.id from rooms r cross join amenities a where floor>1 or a.name<>'Breakfast';
insert into tax_rules(name,rate,valid_from,valid_until) values('Demo tax',5,'2020-01-01','2100-01-01');
insert into coupons(code,discount_type,discount_value,max_discount,min_booking_amount,usage_limit,per_user_limit,valid_from,valid_until)
 values('WELCOME','PERCENT',10,500,1000,10000,1,now(),now()+interval '1 year');
