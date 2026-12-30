alter table gaweb.players add column joined timestamptz not null default clock_timestamp();
