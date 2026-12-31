package eg.gaweb.game;

import eg.gaweb.accounts.Presence;
import eg.gaweb.content.Curriculum;
import eg.gaweb.content.Topics;
import java.security.Principal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Dashboard {
    private final JdbcTemplate db;
    private final Rewards rewards;
    private final Presence presence;
    private final Topics topics;
    private final Curriculum curriculum;

    Dashboard(JdbcTemplate db,Rewards rewards,Presence presence,Topics topics,Curriculum curriculum) {
        this.db=db;
        this.rewards=rewards;
        this.presence=presence;
        this.topics=topics;
        this.curriculum=curriculum;
    }

    record User(long id,String displayName,String avatar,String role,String preferredLanguage,Integer grade,
        long xp,Integer level,long rating,String league,Long globalRank,long coins,long streak) {}
    record Statistics(long completedMatches,long rankedMatches,Instant lastActivity,long practiceAnswers,
        long correctAnswers,Double accuracy,Long wins,Long losses,Long draws,Long completedPracticeSessions) {}
    record Match(UUID code,String mode,int score,Instant played) {}
    record Session(UUID code,String mode,Instant expires) {}
    record Home(User user,Statistics statistics,Presence.Summary platform,List<Match> recentMatches,
        List<Session> resumableSessions,List<Topics.Topic> recentTopics,List<Game> games,
        List<Topics.Topic> ownedTopics,List<Curriculum.Node> recommendations) {}

    private static long number(Map<String,Object> values,String key) {
        return ((Number)values.get(key)).longValue();
    }

    @GetMapping("/dashboard")
    Home home(Principal actor) {
        String user=actor.getName();
        long id=Long.parseLong(user);
        var totals=rewards.totals(id);
        var profile=db.queryForObject("""
            with standings as (
              select a.id,rank() over(order by sum(r.rating_delta) desc) position
              from gaweb.results r join gaweb.accounts a on a.id=r.player
              where r.mode='RANKED' and a.public_profile and not a.minor and not a.suspended group by a.id
            )
            select name,avatar,role,board_grade,position from gaweb.accounts left join standings using(id) where id=?
            """,(r,n)->new User(id,r.getString("name"),r.getString("avatar"),r.getString("role"),null,
                r.getObject("board_grade",Integer.class),number(totals,"xp"),null,number(totals,"rating"),
                (String)totals.get("league"),r.getObject("position",Long.class),number(totals,"coins"),
                number(totals,"streak")),id);
        var stats=db.queryForObject("""
            select count(*) attempts,count(*) filter(where correct) hits,
              (select count(*) from gaweb.results where player=? and mode='RANKED') ranked,
              greatest(max(attempted_at),(select max(played) from gaweb.results where player=?)) latest
            from gaweb.attempts where account_id=?
            """,(r,n)->{
                long attempts=r.getLong("attempts");
                long hits=r.getLong("hits");
                return new Statistics(number(totals,"matches"),r.getLong("ranked"),
                    r.getTimestamp("latest")==null?null:r.getTimestamp("latest").toInstant(),attempts,hits,
                    attempts==0?null:(double)hits/attempts,null,null,null,null);
            },id,id,id);
        var recent=db.query("""
            select game,mode,score,played from gaweb.results where player=? order by played desc,game limit 10
            """,(r,n)->new Match(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),r.getTimestamp(4).toInstant()),id);
        var resume=db.query("""
            select code,mode,expires from gaweb.games join gaweb.players on game=code
            where player=? and not finished and not cancelled and expires>now() order by expires limit 10
            """,(r,n)->new Session(r.getObject(1,UUID.class),r.getString(2),r.getTimestamp(3).toInstant()),id);
        return new Home(profile,stats,presence.summary(),recent,resume,topics.recent(user),catalog(actor),topics.owned(user),
            profile.grade()==null?List.of():curriculum.grades(user,profile.grade()));
    }

    record Game(Arena.Mode id,String nameAr,String nameEn,String descriptionAr,String descriptionEn,
        String category,int minPlayers,int maxPlayers,boolean multiplayerRequired,boolean rated,
        String availability,String unavailableReason) {}

    private static Game game(boolean eligible,Arena.Mode mode,String ar,String en,String arText,String enText,String category,int max) {
        boolean multi=mode.lobby() || mode==Arena.Mode.ASYNC;
        return new Game(mode,ar,en,arText,enText,category,multi?2:1,max,multi,mode==Arena.Mode.RANKED,
            multi && !eligible ? "LOCKED" : switch(mode) {
                case DAILY, RANKED -> "AUTOMATIC";
                default -> "SOURCE_REQUIRED";
            },multi && !eligible ? "MULTIPLAYER_RESTRICTED" : null);
    }

    @GetMapping("/games/catalog")
    List<Game> catalog(Principal actor) {
        boolean eligible=db.queryForObject("""
            select verified and not suspended and (not minor or (multiplayer_allowed and guardian_id is not null))
            from gaweb.accounts where id=?
            """,Boolean.class,Long.valueOf(actor.getName()));
        return List.of(
            game(eligible,Arena.Mode.CLASSIC,"كلاسيك","Classic","حل الأسئلة على مهلك","Play a solo round","PRACTICE",1),
            game(eligible,Arena.Mode.RANKED,"تصنيف","Ranked","نافس على الترتيب","Compete for rating","COMPETITIVE",2),
            game(eligible,Arena.Mode.FRIENDLY,"ودي","Friendly","العب مع صاحبك","Challenge a friend","SOCIAL",2),
            game(eligible,Arena.Mode.BOT,"ضد الكمبيوتر","Bot","واجه الكمبيوتر","Play a computer opponent","PRACTICE",1),
            game(eligible,Arena.Mode.SPEED,"سرعة","Speed","جاوب قبل الوقت ما يخلص","Race the clock","TIMED",1),
            game(eligible,Arena.Mode.SURVIVAL,"بقاء","Survival","كمّل من غير غلط","Keep answering correctly","PRACTICE",1),
            game(eligible,Arena.Mode.TEAM,"فرق","Team","اجمع نقط مع فريقك","Score together","SOCIAL",32),
            game(eligible,Arena.Mode.ROYALE,"آخر لاعب","Royale","حاول تفضل للآخر","Stay in the elimination round","SOCIAL",32),
            game(eligible,Arena.Mode.ROOM,"أوضة","Room","العب مع المجموعة","Join a group game","SOCIAL",32),
            game(eligible,Arena.Mode.DAILY,"تحدي النهارده","Daily","جرّب أسئلة اليوم","Try today's selection","CHALLENGE",1),
            game(eligible,Arena.Mode.TOURNAMENT,"بطولة","Tournament","اتأهل للدور الجاي","Advance through rounds","SOCIAL",32),
            game(eligible,Arena.Mode.ADVENTURE,"مغامرة","Adventure","عدّي المراحل","Progress along a route","CHALLENGE",1),
            game(eligible,Arena.Mode.CARDS,"كروت","Cards","راجع بالكروت","Review flashcards","STUDY",1),
            game(eligible,Arena.Mode.EXAM,"امتحان","Exam","اختبر نفسك","Take a practice test","STUDY",1),
            game(eligible,Arena.Mode.ASYNC,"كل واحد في وقته","Async","العب دورك وقت ما يناسبك","Play at different times","SOCIAL",32));
    }
}
