alter table gaweb.games
    add column settings jsonb,
    add column bracket jsonb not null default '[]',
    add column difficulty int not null default 65 check (difficulty in (35,65,90));

create table gaweb.adventures (
    player bigint references gaweb.accounts on delete cascade,
    route text not null,
    cleared int not null check (cleared between 0 and 30),
    updated timestamptz not null default now(),
    primary key (player,route)
);
