create table gaweb.games(
 code uuid primary key, host bigint references gaweb.accounts on delete cascade,
 mode text not null, rounds jsonb not null, seconds int not null,
 starts timestamptz, expires timestamptz default now()+interval '1 hour',
 cancelled boolean default false
);
create index on gaweb.games(expires);
create table gaweb.players(
 game uuid references gaweb.games on delete cascade,
 player bigint references gaweb.accounts on delete cascade,
 ready boolean default false, score int default 0, turn int default 0,
 finished boolean default false, primary key(game,player)
);
create index on gaweb.players(player);
create table gaweb.moves(
 game uuid, player bigint, turn int, correct boolean not null,
 primary key(game,player,turn), foreign key(game,player) references gaweb.players on delete cascade
);
create table gaweb.competition_pool(id serial primary key,payload jsonb not null);
insert into gaweb.competition_pool(payload) values
('{"title":"١٧ + ١٩","options":["٣٤","٣٦","٣٨"],"answers":[1]}'),
('{"title":"54 ÷ 6","options":["9","8","7"],"answers":[0]}'),
('{"title":"٨ × ٧","options":["٤٨","٥٤","٥٦"],"answers":[2]}');
