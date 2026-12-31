alter table gaweb.games add column invite varchar(12);
create unique index game_invite on gaweb.games(invite) where invite is not null;
