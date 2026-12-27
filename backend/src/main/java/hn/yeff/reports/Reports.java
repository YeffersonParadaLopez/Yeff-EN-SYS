package hn.yeff.reports;

import hn.yeff.identity.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
public class Reports {
    private static final String PATH = "/api/teacher/groups/{group}/blocks/{block}/report";
    private final JdbcTemplate db;
    private final UserService users;
    public Reports(JdbcTemplate db, UserService users) { this.db=db; this.users=users; }

    record Plan(@Min(0) @Max(100) int errorWeight, @Min(0) @Max(100) int requestWeight, @Size(max=12000) String text) {}
    record Exam(@Positive long studentId, @NotBlank @Size(max=100) String title,
                @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer=3, fraction=2) BigDecimal grade) {}
    record Written(long studentId, String title, BigDecimal grade, String date) {}
    record Performance(long studentId, long lessonId, int version, String title, int correct, int total, String date) {}
    record Study(long studentId, String name, int reinforcements, long seconds) {}
    record Topic(String topic, int students, int errors, int firstErrors, int requests, int combined,
                 int mistakes, String mostMissed) {}
    record Result(Plan plan,List<Study> students,List<Performance> exams,List<Topic> topics,List<Written> written) {}

    private void access(Principal p,long group,int block,boolean lock) {
        var ids=db.queryForList("""
            SELECT g.id FROM academy_group g JOIN class_block b ON b.group_id=g.id
            WHERE g.id=? AND g.teacher_id=? AND b.block_no=?
            """ + (lock ? " FOR UPDATE" : ""),Long.class,group,users.idOf(p.getName()),block);
        if(ids.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Bloque no encontrado.");
    }

    @PostMapping(PATH + "/plan")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void save(Principal p,@PathVariable long group,@PathVariable int block,@Valid @RequestBody Plan plan) {
        access(p,group,block,true);
        if(plan.errorWeight+plan.requestWeight==0) throw new ResponseStatusException(BAD_REQUEST,"Usá al menos un peso positivo.");
        db.update("DELETE FROM review_plan WHERE group_id=? AND block_no=?",group,block);
        db.update("INSERT INTO review_plan(group_id,block_no,error_weight,request_weight,lesson_plan) VALUES(?,?,?,?,?)",
                group,block,plan.errorWeight,plan.requestWeight,plan.text);
    }

    @PostMapping(PATH + "/written")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void recordWritten(Principal p,@PathVariable long group,@PathVariable int block,@Valid @RequestBody Exam exam) {
        access(p,group,block,true);
        if(db.queryForObject("SELECT COUNT(*) FROM enrollment WHERE group_id=? AND student_id=?",Integer.class,group,exam.studentId)==0)
            throw new ResponseStatusException(NOT_FOUND,"Alumno no inscrito en este grupo.");
        db.update("INSERT INTO written_exam(id,group_id,block_no,student_id,title,grade) VALUES(academic_id.NEXTVAL,?,?,?,?,?)",
                group,block,exam.studentId,exam.title.strip(),exam.grade);
    }

    private static final class Counts {
        final Set<Long> seen=new HashSet<>(),wrong=new HashSet<>(),first=new HashSet<>(),help=new HashSet<>();
        final Map<String,Integer> prompts=new TreeMap<>();
        Topic toTopic(String name) {
            var combined=new HashSet<>(wrong);
            combined.addAll(help);
            String prompt=prompts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
            return new Topic(name,seen.size(),wrong.size(),first.size(),help.size(),combined.size(),
                    prompts.values().stream().mapToInt(i->i).sum(),prompt);
        }
    }

    private static final String EXAMS = """
        FROM learning_attempt a JOIN lesson l ON l.id=a.lesson_id
        JOIN lesson_release v ON v.lesson_id=a.lesson_id AND v.version_no=a.lesson_version
        JOIN attempt_item i ON i.attempt_id=a.id JOIN bank_question q ON q.id=i.question_id
        WHERE l.group_id=? AND l.block_no=? AND a.activity='EXAM' AND a.finished_at IS NOT NULL
        AND a.voided_at IS NULL AND NOT EXISTS
        (SELECT 1 FROM attempt_item x WHERE x.attempt_id=a.id AND x.pending_review=1)
        """;

    @GetMapping(PATH)
    @Transactional(readOnly=true)
    Result report(Principal p, @PathVariable long group,@PathVariable int block) {
        access(p,group,block,false);
        var plan=db.query("SELECT error_weight,request_weight,lesson_plan FROM review_plan WHERE group_id=? AND block_no=?",
                (r,n)->new Plan(r.getInt(1),r.getInt(2),r.getString(3)),group,block)
                .stream().findFirst().orElse(new Plan(60,40,""));
        var students=db.query("""
            SELECT u.id,u.display_name,COALESCE(h.reinforcements,0),COALESCE(h.seconds_tracked,0)
            FROM app_user u JOIN enrollment e ON e.student_id=u.id
            LEFT JOIN (
                SELECT a.student_id,SUM(a.active_seconds) AS seconds_tracked,
                SUM(CASE WHEN a.activity='REINFORCEMENT' AND a.finished_at IS NOT NULL THEN 1 ELSE 0 END) AS reinforcements
                FROM learning_attempt a JOIN lesson l ON l.id=a.lesson_id WHERE l.group_id=? AND l.block_no=?
                AND a.voided_at IS NULL GROUP BY a.student_id
            ) h ON h.student_id=u.id WHERE e.group_id=? ORDER BY u.display_name
            """,(r,n)->new Study(r.getLong(1),r.getString(2),r.getInt(3),r.getLong(4)),group,block,group);
        var exams=db.query("""
            SELECT a.student_id,a.lesson_id,a.lesson_version,v.title,SUM(i.is_correct),COUNT(*),a.finished_at
            """+ EXAMS + """
            GROUP BY a.id,a.student_id,a.lesson_id,a.lesson_version,v.title,a.finished_at ORDER BY a.finished_at,a.id
            """,(r,n)->new Performance(r.getLong(1),r.getLong(2),r.getInt(3),r.getString(4),
                    r.getInt(5),r.getInt(6),r.getTimestamp(7).toInstant().toString()),group,block);
        var counts=new TreeMap<String,Counts>(String.CASE_INSENSITIVE_ORDER);
        var firstAttempt=new HashMap<String,Long>();
        db.query("""
            SELECT a.id,a.student_id,a.lesson_id,q.topic,i.is_correct,q.prompt
            """+EXAMS+" ORDER BY a.finished_at,a.id",r->{
            long student=r.getLong(2),attempt=r.getLong(1);
            boolean first=firstAttempt.computeIfAbsent(student+"."+r.getLong(3),k->attempt)==attempt;
            Counts row=counts.computeIfAbsent(r.getString(4),k->new Counts());
            row.seen.add(student);
            if(r.getInt(5)==0) {
                row.wrong.add(student);
                if(first) row.first.add(student);
                row.prompts.merge(r.getString(6),1,Integer::sum);
            }
        },group,block);
        db.query("""
            SELECT q.topic,a.student_id FROM review_request r JOIN bank_question q ON q.id=r.question_id
            JOIN learning_attempt a ON a.id=r.attempt_id JOIN lesson l ON l.id=a.lesson_id
            WHERE l.group_id=? AND l.block_no=? AND r.resolved_at IS NULL
            """,r->{counts.computeIfAbsent(r.getString(1),k->new Counts()).help.add(r.getLong(2));},group,block);
        var written=db.query("""
            SELECT student_id,title,grade,recorded_at FROM written_exam WHERE group_id=? AND block_no=? ORDER BY id DESC
            """,(r,n)->new Written(r.getLong(1),r.getString(2),r.getBigDecimal(3),r.getTimestamp(4).toInstant().toString()),group,block);
        return new Result(plan,students,exams,counts.entrySet().stream().map(e->e.getValue().toTopic(e.getKey())).toList(),written);
    }

    // El navegador envía un pulso visible. El servidor limita cada intervalo a 25 segundos.
    @PostMapping("/api/student/attempts/{id}/study")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void study(Principal p,@PathVariable long id) {
        long now=Instant.now().getEpochSecond();
        int changed=db.update("""
            UPDATE learning_attempt SET active_seconds=active_seconds+
              CASE WHEN last_ping=0 OR last_ping>=? THEN 0 ELSE LEAST(25,?-last_ping) END, last_ping=?
            WHERE id=? AND student_id=? AND finished_at IS NULL AND voided_at IS NULL
              AND lesson_id IN (SELECT l.id FROM lesson l JOIN academy_group g ON g.id=l.group_id
                WHERE g.active_block=l.block_no AND l.archived=0)
            """,now,now,now,id,users.idOf(p.getName()));
        if(changed==0) throw new ResponseStatusException(NOT_FOUND,"Intento no disponible.");
    }
}
