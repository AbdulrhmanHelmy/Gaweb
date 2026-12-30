create table gaweb.circles (
 id int generated always as identity primary key,
 owner bigint not null references gaweb.accounts on delete cascade,
 title varchar(100) not null,
 classroom boolean not null,
 invite uuid not null unique default gen_random_uuid()
);
create index circles_owner on gaweb.circles(owner);
create table gaweb.members (
 circle int references gaweb.circles on delete cascade,
 person bigint references gaweb.accounts on delete cascade,
 joined timestamptz not null default now(),
 primary key(circle,person)
);
create index members_person on gaweb.members(person);
create table gaweb.tasks (
 circle int references gaweb.circles on delete cascade,
 question bigint references gaweb.content on delete cascade,
 assigned timestamptz not null default now(),
 primary key(circle,question)
);
create table gaweb.reactions (
 person bigint references gaweb.accounts on delete cascade,
 item bigint references gaweb.content on delete cascade,
 saved boolean not null default false,
 stars int check(stars between 1 and 5),
 reaction text check(reaction in ('👏','🔥','💡')),
 changed timestamptz not null default now(),
 primary key(person,item)
);
create index reaction_item on gaweb.reactions(item,changed);
create table gaweb.connections (
 person bigint references gaweb.accounts on delete cascade,
 target bigint references gaweb.accounts on delete cascade,
 follows boolean not null default false,
 requested boolean not null default false,
 blocked boolean not null default false,
 check(person<>target),
 primary key(person,target)
);
create table gaweb.reports (
 id serial primary key,
 reporter bigint references gaweb.accounts on delete set null,
 item bigint references gaweb.content on delete cascade,
 reason varchar(500) not null,
 resolved boolean not null default false,
 created timestamptz not null default now()
);
create unique index open_reports on gaweb.reports(reporter,item) where not resolved;
