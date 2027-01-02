alter table gaweb.games add column knockout_turn integer not null default 0,
    add column knockout_start integer not null default 0,
    add column knockout_draw boolean not null default false;
update gaweb.games set knockout_turn=jsonb_array_length(bracket)-1,
    knockout_start=jsonb_array_length(bracket)-1 where mode='TOURNAMENT' and bracket is not null;
