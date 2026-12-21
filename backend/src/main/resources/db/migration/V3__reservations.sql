create table bookings(
 id uuid primary key default gen_random_uuid(),booking_reference text unique not null default upper(encode(gen_random_bytes(9),'hex')),
 guest_id uuid not null references users,created_by uuid not null references users,allocation_id uuid not null unique,
 kind text generated always as ('BOOKING'::text) stored,foreign key(allocation_id,kind) references room_allocations(id,allocation_type),
 guest_count int not null check(guest_count>0),status text not null default 'PENDING'
 check(status in ('PENDING','CONFIRMED','CHECKED_IN','CHECKED_OUT','CANCELLED')),
 subtotal numeric(14,2) not null,discount_amount numeric(14,2) not null,tax_amount numeric(14,2) not null,
 total_amount numeric(14,2) not null check(total_amount=subtotal-discount_amount+tax_amount and total_amount>0),
 currency char(3) default 'INR',policy jsonb not null,created_at timestamptz default now(),
 checked_in_at timestamptz,checked_out_at timestamptz,cancelled_at timestamptz,cancellation_reason text
);
create index guest_bookings on bookings(guest_id,created_at desc);
create index booking_status on bookings(status,created_at);
create table booking_nights(booking_id uuid references bookings,stay_date date,final_price numeric(14,2) not null,
 primary key(booking_id,stay_date));
create table booking_history(id bigserial primary key,booking_id uuid references bookings,previous_status text,new_status text,
 changed_by uuid references users,changed_at timestamptz default now());
create table coupon_redemptions(booking_id uuid primary key references bookings,coupon_id uuid references coupons,
 user_id uuid references users,discount_amount numeric(14,2),active boolean default true);
create index coupon_usage on coupon_redemptions(coupon_id,user_id) where active;
create table idempotency_records(
 user_id uuid references users,operation text,idempotency_key varchar(150),request_hash text not null,
 response_body text,created_at timestamptz default now(),primary key(user_id,operation,idempotency_key)
);
create view stays as select b.*,a.room_id,a.start_date,a.end_date,a.hold_expires_at,r.room_number,r.room_type_id
 from bookings b join room_allocations a on a.id=b.allocation_id join rooms r on r.id=a.room_id;
