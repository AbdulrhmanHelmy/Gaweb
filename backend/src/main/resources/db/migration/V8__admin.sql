alter table gaweb.accounts add column suspended boolean not null default false;
create table gaweb.audit_log(
    id bigint generated always as identity primary key,
    actor bigint references gaweb.accounts on delete set null,
    operation text not null,
    target text not null,
    created timestamptz not null default now()
);
create table gaweb.ai_policy (
    singleton boolean primary key default true check(singleton),
    daily integer not null check(daily between 0 and 100)
);
insert into gaweb.ai_policy(daily) values(10);
