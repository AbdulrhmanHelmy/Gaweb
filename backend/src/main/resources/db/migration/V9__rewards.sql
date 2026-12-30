create table gaweb.results (
 game uuid not null, player bigint references gaweb.accounts on delete cascade,
 mode text not null, score int not null, rating_delta int not null default 0,
 played timestamptz default now(), primary key(game,player)
);
create index player_results on gaweb.results(player,played);
create index result_season on gaweb.results(played);
create table gaweb.cosmetics (
 player bigint references gaweb.accounts on delete cascade,
 item text not null check(item in ('🌙','🦅','💎')),
 primary key(player,item)
);
create function gaweb.finish_game() returns trigger language plpgsql as $$
declare kind text;
begin
 select mode into kind from gaweb.games where code=new.game;
 insert into gaweb.results(game,player,mode,score)
 values(new.game,new.player,kind,new.score) on conflict do nothing;
 if kind='RANKED' and (select count(*)=2 and bool_and(finished) from gaweb.players where game=new.game) then
   update gaweb.results r set rating_delta=sign(r.score-other.score)*16
   from gaweb.results other where r.game=new.game and other.game=r.game and other.player<>r.player;
 end if;
 return new;
end $$;
create trigger game_result after update of finished on gaweb.players
for each row when(new.finished and not old.finished) execute function gaweb.finish_game();
