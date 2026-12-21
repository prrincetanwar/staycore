create table payments(
 id uuid primary key default gen_random_uuid(),booking_id uuid not null references bookings,
 purpose text not null check(purpose in ('ROOM','EXTRA')),amount numeric(14,2) not null check(amount>0),
 status text not null default 'CREATED' check(status in ('CREATED','SUCCESS','FAILED','REFUNDED','PARTIALLY_REFUNDED')),
 paid_at timestamptz,created_at timestamptz default now()
);
create unique index one_attempt on payments(booking_id,purpose) where status='CREATED' or (purpose='ROOM' and status='SUCCESS');
create index collections on payments(paid_at);
create table webhook_events(provider_event_id uuid primary key,payment_id uuid references payments,received_at timestamptz default now());
create table refunds(id uuid primary key default gen_random_uuid(),payment_id uuid not null references payments,
 amount numeric(14,2) not null check(amount>0),reason text not null,status text default 'REQUESTED',completed_at timestamptz);
create index refund_payment on refunds(payment_id);
create table extra_charges(id uuid primary key default gen_random_uuid(),booking_id uuid references bookings,
 category text not null,description text not null,quantity int not null check(quantity>0),unit_price numeric(14,2) not null check(unit_price>0),
 tax_rate numeric(6,2) not null check(tax_rate between 0 and 100),created_by uuid references users,
 amount numeric(14,2) generated always as (round(quantity*unit_price*(1+tax_rate/100),2)) stored);
create index charge_booking on extra_charges(booking_id);
create table invoices(id uuid primary key default gen_random_uuid(),booking_id uuid unique not null references bookings,
 invoice_number bigint generated always as identity unique,issued_at timestamptz default now(),total_amount numeric(14,2) not null,pdf bytea);
create table invoice_items(id bigserial primary key,invoice_id uuid references invoices,description text,quantity int,unit_price numeric(14,2),tax_amount numeric(14,2),total numeric(14,2));
create view bills as select b.id,b.guest_id,b.total_amount,coalesce(c.extra,0) extras,
 b.total_amount+coalesce(c.extra,0)-coalesce(p.paid,0) balance from bookings b
 left join (select booking_id,sum(amount) extra from extra_charges group by booking_id)c on c.booking_id=b.id
 left join (select booking_id,sum(amount) paid from payments where paid_at is not null group by booking_id)p on p.booking_id=b.id;
