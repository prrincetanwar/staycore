create extension if not exists btree_gist;
create table room_types(
 id uuid primary key default gen_random_uuid(),name varchar(80) unique not null,description text,
 capacity int not null check(capacity>0),base_price numeric(14,2) not null check(base_price>0),
 active boolean not null default true,version bigint not null default 0
);
create index room_filter on room_types(active,capacity,base_price);
create table rooms(
 id uuid primary key default gen_random_uuid(),room_number varchar(20) unique not null,
 room_type_id uuid not null references room_types,floor int not null,price_override numeric(14,2) check(price_override>0),
 operational_status text default 'ACTIVE' not null check(operational_status in ('ACTIVE','MAINTENANCE','INACTIVE')),
 housekeeping_status text default 'CLEAN' not null check(housekeeping_status in ('CLEAN','DIRTY','CLEANING')),
 version bigint not null default 0
);
create index room_category on rooms(room_type_id,operational_status);
create table amenities(id uuid primary key default gen_random_uuid(),name text not null unique,description text);
create table room_amenities(room_id uuid references rooms,amenity_id uuid references amenities,primary key(room_id,amenity_id));
create table room_images(id uuid primary key default gen_random_uuid(),room_id uuid not null references rooms,
 image_url text not null check(image_url ~ '^https://'),display_order int default 0);
create table room_allocations(
 id uuid primary key default gen_random_uuid(),room_id uuid not null references rooms,
 start_date date not null,end_date date not null check(end_date>start_date),
 stay_range daterange generated always as (daterange(start_date,end_date,'[)')) stored,
 allocation_type text not null check(allocation_type in ('BOOKING','MAINTENANCE')),
 active boolean not null default true,hold_expires_at timestamptz,released_at timestamptz,
 unique(id,allocation_type),
 -- No volatile clock predicate here. Expiry must explicitly release an allocation.
 constraint no_overlap exclude using gist(room_id with =,stay_range with &&) where (active)
);
create index pending_expiry on room_allocations(hold_expires_at) where active and hold_expires_at is not null;
create table maintenance_blocks(
 id uuid primary key default gen_random_uuid(),allocation_id uuid not null unique,
 kind text generated always as ('MAINTENANCE'::text) stored,reason text not null,created_by uuid references users,
 completed_at timestamptz,outcome text,foreign key(allocation_id,kind) references room_allocations(id,allocation_type)
);
create table pricing_rules(
 id uuid primary key default gen_random_uuid(),room_type_id uuid not null references room_types,name text not null,
 start_date date not null,end_date date not null check(end_date>start_date),weekend_only boolean default false,
 adjustment_type text not null check(adjustment_type in ('FIXED','PERCENT')),adjustment_value numeric(14,2) not null,
 priority int not null,active boolean default true
);
create index pricing_dates on pricing_rules(room_type_id,start_date,end_date) where active;
create table tax_rules(id uuid primary key default gen_random_uuid(),name text not null,
 rate numeric(6,2) not null check(rate between 0 and 100),valid_from date not null,valid_until date not null check(valid_until>valid_from),active boolean default true);
create table coupons(
 id uuid primary key default gen_random_uuid(),code text unique not null,discount_type text check(discount_type in ('FIXED','PERCENT')) not null,
 discount_value numeric(14,2) not null check(discount_value>0),max_discount numeric(14,2) not null check(max_discount>0),
 min_booking_amount numeric(14,2) not null check(min_booking_amount>=0),usage_limit int not null check(usage_limit>0),
 per_user_limit int not null check(per_user_limit>0),valid_from timestamptz not null,valid_until timestamptz not null check(valid_until>valid_from),active boolean default true
);

-- A single pricing function keeps search and reservation totals consistent.
create function nightly(category uuid,base numeric,night date) returns numeric language sql stable as $$
 select greatest(1,round(coalesce((
   select case adjustment_type when 'PERCENT' then base*(1+adjustment_value/100) else base+adjustment_value end
   from pricing_rules where room_type_id=category and active and night>=start_date and night<end_date
   and (not weekend_only or extract(isodow from night)>=6)
   order by priority desc,id limit 1),base),2))
$$;
create view catalog as select r.id,r.room_number,r.room_type_id,r.floor,r.version,r.operational_status,
 t.name,t.capacity,t.description,coalesce(r.price_override,t.base_price) price,
 array_to_string(array(select a.name from room_amenities x join amenities a on a.id=x.amenity_id where x.room_id=r.id order by a.name),',') amenities,
 (select image_url from room_images where room_id=r.id order by display_order,id limit 1) image
 from rooms r join room_types t on t.id=r.room_type_id where t.active and r.operational_status='ACTIVE';
