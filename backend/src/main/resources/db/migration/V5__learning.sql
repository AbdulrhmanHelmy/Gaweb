create table gaweb.attempts (
    id bigint generated always as identity primary key,
    account_id bigint not null references gaweb.accounts on delete cascade,
    question_id bigint not null references gaweb.content on delete cascade,
    question_version int not null,
    subject varchar(100) not null,
    topic varchar(100) not null,
    correct boolean not null,
    attempted_at timestamptz not null default now(),
    due timestamptz not null
);
create index attempts_recent on gaweb.attempts(account_id,id desc);
create index attempts_question on gaweb.attempts(account_id,question_id,id desc);
