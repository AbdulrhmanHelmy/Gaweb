create table gaweb.accounts (
    id bigint generated always as identity primary key,
    email varchar(254) unique not null,
    password_hash text not null,
    name varchar(60) not null,
    role text not null default 'STUDENT' check (role in ('STUDENT','CREATOR','TEACHER','PARENT','MODERATOR','ADMIN')),
    avatar varchar(16) not null default '⭐',
    public_profile boolean not null default false,
    minor boolean not null,
    guardian_id bigint references gaweb.accounts on delete set null,
    verified boolean not null default false,
    session_version bigint not null default 0,
    check (not minor or (not public_profile and role='STUDENT'))
);

create table gaweb.account_links (
    account_id bigint references gaweb.accounts on delete cascade,
    purpose text check (purpose in ('verify','reset','consent')),
    digest bytea unique not null,
    recipient text not null,
    expires timestamptz not null,
    primary key(account_id, purpose)
);

create table gaweb.auth_limits (
    bucket bytea primary key,
    attempts integer not null,
    expires timestamptz not null
);
create index auth_expiry on gaweb.auth_limits(expires);
