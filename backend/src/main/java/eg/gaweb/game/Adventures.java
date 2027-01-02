package eg.gaweb.game;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;
import static eg.gaweb.game.Arena.check;

@Service
class Adventures {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;

    Adventures(JdbcTemplate db,ObjectMapper mapper) {
        this.db=db;
        this.mapper=mapper;
    }

    record Route(UUID id,List<Long> ids,List<Arena.Round> deck) {}

    String key(Arena.Rules rules) {
        return mapper.writeValueAsString(Arrays.asList(rules.sourceId(),rules.questions(),rules.count(),
            rules.language(),rules.questionDifficulty()));
    }

    Optional<Route> find(long player,String key) {
        return db.query("""
            select id,to_json(ids)::text,snapshot::text from gaweb.routes
            where owner=? and source_key=? order by version desc limit 1
            """,(rs,n)->new Route(rs.getObject(1,UUID.class),
                Arrays.asList(mapper.readValue(rs.getString(2),Long[].class)),
                Arrays.asList(mapper.readValue(rs.getString(3),Arena.Round[].class))),player,key).stream().findFirst();
    }

    UUID freeze(long player,String key,List<Long> ids,List<Arena.Round> deck,String legacy) {
        UUID route=UUID.randomUUID();
        db.update("insert into gaweb.routes(id,owner,source_key,ids,snapshot) values(?,?,?,?,?::jsonb)",
            route,player,key,ids.toArray(Long[]::new),mapper.writeValueAsString(deck));
        db.update("""
            insert into gaweb.adventures(player,route,cleared)
            select player,?,cleared from gaweb.adventures where player=? and route=?
            """,route.toString(),player,legacy);
        return route;
    }

    int checkpoint(long player,UUID route) {
        return db.queryForObject("""
            select coalesce((select cleared from gaweb.adventures where player=? and route=?),0)
            """,Integer.class,player,route.toString());
    }

    void authorize(UUID route,long player,Long root,boolean restricted) {
        check(db.queryForObject("""
            select exists(select from gaweb.routes r where r.id=? and owner=?
              and not exists(select from unnest(r.ids) q where not exists(
                select from gaweb.setup_pool(?,?,false) p join gaweb.content c on c.id=p.id
                where p.id=q and (not ? or c.owner_key=?))))
            """,Boolean.class,route,player,String.valueOf(player),root,restricted,String.valueOf(player)));
    }
}
