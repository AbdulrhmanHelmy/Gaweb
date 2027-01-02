create table gaweb.knockout_pairs(
 game uuid references gaweb.games(code) on delete cascade,
 stage integer not null, pairing integer not null,
 left_id bigint not null, right_id bigint, winner bigint,
 outcome text not null check(outcome in ('BYE','WON','DRAWN')),
 primary key(game,stage,pairing)
);
alter table gaweb.players add column placement integer, add column knockout_outcome text;
alter table gaweb.results add column placement integer, add column outcome text;
create function gaweb.copy_game_outcome() returns trigger language plpgsql as $$
begin
 select p.placement,coalesce(p.knockout_outcome,p.royale_outcome) into new.placement,new.outcome
 from gaweb.players p where p.game=new.game and p.player=new.player;
 return new;
end $$;
create trigger copy_game_outcome before insert on gaweb.results
for each row execute function gaweb.copy_game_outcome();
