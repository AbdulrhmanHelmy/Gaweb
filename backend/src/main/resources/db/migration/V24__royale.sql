alter table gaweb.players add column royale_outcome text
    check (royale_outcome in ('WON','DRAWN','ELIMINATED')),
    add column eliminated_round integer;
