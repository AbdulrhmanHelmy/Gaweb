create table gaweb.ai_jobs (
    id bigint generated always as identity primary key,
    owner_id bigint not null references gaweb.accounts on delete cascade,
    task text not null,
    status text not null default 'QUEUED' check (status in ('QUEUED','RUNNING','DONE','FAILED','CANCELLED')),
    tokens int not null default 0,
    result jsonb,
    created timestamptz not null default now()
);
create index ai_owner on gaweb.ai_jobs(owner_id,created desc);
