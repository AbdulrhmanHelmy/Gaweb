update gaweb.content c set data=c.data || jsonb_build_object('order',seed.grade)
from (values (102,1),(105,2),(108,3),(111,4),(114,5),(117,6),
             (122,7),(125,8),(128,9),(133,10),(136,11),(139,12)) seed(id,grade)
where c.id=seed.id and c.owner_key is null and c.kind='CURRICULUM'
  and c.data->>'level'='GRADE' and not (c.data ? 'order');
