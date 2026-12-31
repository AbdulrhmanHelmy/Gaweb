-- Retire all legacy shared questions, including public imports and in-flight snapshots.
update gaweb.games set cancelled=true where mode='RANKED' and not cancelled;
delete from gaweb.competition_pool;
create unique index ranked_prompt on gaweb.competition_pool(lower(trim(payload->>'title')));

-- Serialize concurrent imports across stores and keep retired prompts reserved.
create table gaweb.prompt_domains(prompt text primary key, ranked boolean not null);
insert into gaweb.prompt_domains select distinct lower(trim(title)),false from gaweb.content where kind='QUESTION';
insert into gaweb.prompt_domains select distinct lower(trim(snapshot->>'title')),false
    from gaweb.content_history where snapshot->>'title' is not null on conflict do nothing;
create function gaweb.reserve_prompt() returns trigger language plpgsql as $$
declare prompt_key text;
begin
    if tg_table_name='content' then
        if new.kind<>'QUESTION' then return new; end if;
        prompt_key:=lower(trim(new.title));
    else
        prompt_key:=lower(trim(new.payload->>'title'));
    end if;
    insert into gaweb.prompt_domains values(prompt_key,tg_table_name='competition_pool')
    on conflict(prompt) do update set ranked=excluded.ranked
        where gaweb.prompt_domains.ranked=excluded.ranked;
    if not found then raise exception 'Conflicting question domain' using errcode='23514'; end if;
    return new;
end $$;
create trigger practice_only before insert or update of title,kind on gaweb.content
for each row execute function gaweb.reserve_prompt();
create trigger ranked_only before insert on gaweb.competition_pool
for each row execute function gaweb.reserve_prompt();

create table gaweb.spectators(
 game uuid references gaweb.games on delete cascade,
 viewer bigint references gaweb.accounts on delete cascade,
 primary key(game,viewer)
);
create index spectator_sessions on gaweb.spectators(viewer);
create function gaweb.freeze_rounds() returns trigger language plpgsql as $$
begin
    raise exception 'Immutable match snapshot';
end $$;
create trigger fixed_deck before update of rounds,mode,seconds on gaweb.games
for each row execute function gaweb.freeze_rounds();

create or replace function gaweb.ranked_subjects() returns trigger language plpgsql as $$
begin
    if new.mode='RANKED' then
        new.subjects := array(
            select distinct question->>'subject' from gaweb.games g
            cross join lateral jsonb_array_elements(g.rounds) question
            where g.code=new.game and question->>'subject' is not null
        );
    end if;
    return new;
end $$;
