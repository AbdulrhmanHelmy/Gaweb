create table gaweb.routes (
 id uuid primary key,
 owner bigint not null references gaweb.accounts on delete cascade,
 source_key text not null,
 version integer not null default 1,
 ids bigint[] not null,
 snapshot jsonb not null,
 unique(owner,source_key,version)
);
alter table gaweb.games add column route_id uuid references gaweb.routes on delete cascade;
