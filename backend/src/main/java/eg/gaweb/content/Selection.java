package eg.gaweb.content;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class Selection {
    private final JdbcTemplate db;
    public Selection(JdbcTemplate db) { this.db=db; }

    public List<Long> practice(String user,long root) {
        return db.queryForList("""
            with recursive pool as (
              select c.id,c.kind,c.owner_key,c.approved,exists(select from gaweb.content_access where content_id=c.id and account_id=?) shared from gaweb.content c
              where id=? and kind in ('BANK','CURRICULUM') and gaweb.visible(id,?,true)
              union select c.id,c.kind,c.owner_key,c.approved,p.shared or exists(
                select from gaweb.content_access where content_id=c.id and account_id=?) from gaweb.content c
              join pool p on p.id=c.parent_id where c.kind in ('BANK','CURRICULUM','QUESTION','FOLDER')
                and gaweb.visible(c.id,?,true)
            )
            select id from pool where kind='QUESTION' and (owner_key=? or approved
              or shared)
            order by id limit 100
            """,Long.class,Long.valueOf(user),root,user,Long.valueOf(user),user,user);
    }

    public Map<Long,Integer> counts(String user,List<Long> roots,boolean multiplayer) {
        var result=new HashMap<Long,Integer>();
        db.query("""
            select root.id,(select count(*) from gaweb.setup_pool(?,root.id,?)) total
            from unnest(?::bigint[]) root(id)
            """,(org.springframework.jdbc.core.RowCallbackHandler) row->{
                result.put(row.getLong(1),row.getInt(2));
            },user,multiplayer,roots.toArray(Long[]::new));
        return result;
    }

    public List<Long> sample(String user,Long root,boolean multiplayer,boolean onlyOwned,String difficulty,String language) {
        return db.queryForList("""
            select q.id from gaweb.setup_pool(?,?,?) p join gaweb.content q on q.id=p.id
            where (not ? or q.owner_key=?) and (?='' or q.data->>'difficulty'=?) and (?='' or q.language=?) order by random() limit 30
            """,Long.class,user,root,multiplayer,onlyOwned,user,difficulty,difficulty,language,language);
    }
    public int available(String user,Long root,boolean multiplayer,boolean onlyOwned,String difficulty,String language) {
        return db.queryForObject("""
            select count(*) from gaweb.setup_pool(?,?,?) p join gaweb.content q on q.id=p.id
            where (not ? or q.owner_key=?) and (?='' or q.data->>'difficulty'=?) and (?='' or q.language=?)
            """,Integer.class,user,root,multiplayer,onlyOwned,user,difficulty,difficulty,language,language);
    }
}
