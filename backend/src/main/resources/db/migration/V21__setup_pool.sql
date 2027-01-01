create function gaweb.setup_pool(viewer text, root bigint, multi boolean)
returns table(id bigint) language sql stable as $$
 with recursive tree as (
   select c.id,c.kind,exists(select from gaweb.content_access a where a.content_id=c.id and a.account_id=viewer::bigint) shared
   from gaweb.content c where c.id=root and c.kind in ('BANK','CURRICULUM')
     and gaweb.visible(c.id,viewer,true)
   union
   select c.id,c.kind,t.shared or exists(select from gaweb.content_access a where a.content_id=c.id and a.account_id=viewer::bigint)
   from gaweb.content c join tree t on t.id=c.parent_id
   where c.kind in ('CURRICULUM','BANK','FOLDER','QUESTION') and gaweb.visible(c.id,viewer,true)
 )
 select q.id from gaweb.content q left join tree t on t.id=q.id
 where q.kind='QUESTION' and (root is null or t.id is not null)
   and (q.approved and gaweb.visible(q.id,null,false)
     or root is not null and not multi and (q.owner_key=viewer or t.shared or q.approved))
   and jsonb_array_length(q.data->'options')>=2 and jsonb_array_length(q.data->'answers')>0
$$;
