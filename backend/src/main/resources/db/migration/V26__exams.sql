create table gaweb.exams (
 game uuid primary key references gaweb.games on delete cascade,
 deadline timestamptz,
 submitted timestamptz,
 drafts jsonb not null default '{}'
);
create index exam_due on gaweb.exams(deadline) where submitted is null;
