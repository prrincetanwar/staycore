create extension if not exists pgcrypto;
create table users(
 id uuid primary key default gen_random_uuid(),full_name varchar(120) not null,
 email varchar(255) unique not null check(email=lower(email)),phone varchar(20),
 password_hash text not null,role text not null default 'GUEST' check(role in ('ADMIN','RECEPTIONIST','GUEST')),
 enabled boolean not null default true,token_version bigint not null default 0,created_at timestamptz default now()
);
create table refresh_tokens(
 token_hash text primary key,user_id uuid not null references users,family_id uuid not null,
 expires_at timestamptz not null,revoked_at timestamptz
);
create index refresh_family on refresh_tokens(family_id);
create table resets(token_hash text primary key,user_id uuid references users,expires_at timestamptz not null);
create table audit_logs(
 id bigint generated always as identity primary key,actor_id uuid references users,
 action text not null,entity_type text not null,entity_id uuid,correlation_id text,created_at timestamptz default now()
);
create index audit_entity on audit_logs(entity_type,entity_id,created_at desc);
create table outbox_events(
 id uuid primary key default gen_random_uuid(),kind text not null,resource_id uuid not null,correlation_id text,
 due timestamptz not null default now(),attempts int not null default 0,sent_at timestamptz,
 unique(kind,resource_id)
);
create index ready_events on outbox_events(due) where sent_at is null;
create table notifications(
 id uuid primary key default gen_random_uuid(),user_id uuid references users,subject text not null,body text not null,
 attachment uuid,read_at timestamptz,sent_at timestamptz,created_at timestamptz default now()
);
create index notifications_inbox on notifications(user_id,created_at desc);
create table processed_events(id uuid primary key,processed_at timestamptz default now());
