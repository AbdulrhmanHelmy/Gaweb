alter table gaweb.players add column side smallint check (side in (0,1));

-- Preserve the former alternating teams for games already in progress.
with existing as (
    select game,player,(row_number() over(partition by game order by player)-1)%2 as side
    from gaweb.players join gaweb.games on game=code where mode='TEAM' and starts is not null
)
update gaweb.players p set side=e.side from existing e where p.game=e.game and p.player=e.player;
