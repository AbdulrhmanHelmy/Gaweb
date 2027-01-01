
alter table gaweb.games add column queued_at timestamptz, add column scope_id bigint,
 add column entry_rating bigint;
create index waiting_scope on gaweb.games(scope_id,queued_at) where queued_at is not null and starts is null and not cancelled;
alter table gaweb.competition_pool add column scope_id bigint references gaweb.content(id);
create index competitive_scope on gaweb.competition_pool(scope_id,id);

alter table gaweb.games add column private_deck boolean not null default false;
create index due_rooms on gaweb.games(starts) where not cancelled and starts is not null;

create function gaweb.competitive_ids(root bigint) returns table(id integer)
language sql stable as $$
 with recursive nodes as (
   select c.id from gaweb.content c where c.id=root and c.kind='CURRICULUM' and gaweb.visible(c.id,null,false)
   union
   select c.id from gaweb.content c join nodes n on c.parent_id=n.id
   where c.kind='CURRICULUM' and gaweb.visible(c.id,null,false)
 )
 select p.id from gaweb.competition_pool p where root is null and p.scope_id is null
 union all
 select p.id from nodes n join gaweb.competition_pool p on p.scope_id=n.id
$$;

alter table gaweb.games add column paired_code uuid;
create index queue_ticket on gaweb.games(queued_at) where mode='RANKED' and starts is null and not cancelled;
