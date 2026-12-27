package hn.yeff.academic;

import hn.yeff.identity.UserService;
import java.util.HashSet;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
class ClassroomService {
    private final JdbcTemplate db;
    private final UserService users;

    ClassroomService(JdbcTemplate db, UserService users) {
        this.db = db;
        this.users = users;
    }

    void create(String teacher, NewGroup group) {
        long id = nextId();
        try {
            db.update("INSERT INTO academy_group(id, teacher_id, group_name) VALUES(?, ?, ?)",
                    id, users.idOf(teacher), group.name().strip());
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(CONFLICT, "Ya tenés una clase con ese nombre.");
        }
        db.update("INSERT INTO class_block(group_id, block_no, title) VALUES(?, 1, 'Bloque 1')", id);
    }

    void enroll(String teacher, long groupId, NewStudent student) {
        lockGroup(teacher, groupId);
        long id = users.createStudent(student.username(), student.displayName(), student.password());
        db.update("INSERT INTO enrollment(group_id, student_id) VALUES(?, ?)", groupId, id);
    }

    void publish(String teacher, long groupId, NewLesson lesson) {
        int block = lockGroup(teacher, groupId);
        int position = db.queryForObject("""
                SELECT COALESCE(MAX(lesson_no), 0) + 1 FROM lesson
                 WHERE group_id = ? AND block_no = ?
                """, Integer.class, groupId, block);
        if (position > 30) {
            throw new ResponseStatusException(CONFLICT, "El bloque ya tiene 30 sesiones.");
        }
        int size = lesson.questionsPerAttempt() == null ? lesson.questions().size() : lesson.questionsPerAttempt();
        if (size > lesson.questions().size()) {
            throw new ResponseStatusException(BAD_REQUEST, "El banco no tiene suficientes preguntas por intento.");
        }
        long lessonId = nextId();
        db.update("""
                INSERT INTO lesson(id, group_id, block_no, lesson_no, title, batch_size)
                VALUES(?, ?, ?, ?, ?, ?)
                """, lessonId, groupId, block, position, lesson.title().strip(), size);
        var prompts = new HashSet<String>();
        for (NewQuestion question : lesson.questions()) {
            if (!prompts.add(Grading.normalize(question.prompt()))) {
                throw new ResponseStatusException(BAD_REQUEST, "Revisá las consignas repetidas en la sesión.");
            }
            long id = nextId();
            db.update("""
                    INSERT INTO bank_question(id, lesson_id, prompt, topic, explanation, difficulty)
                    VALUES(?, ?, ?, ?, ?, ?)
                    """, id, lessonId, question.prompt().strip(), question.topic().strip(),
                    question.explanation().strip(), question.difficulty() == null ? 1 : question.difficulty());
            int variant = 0;
            for (String answer : question.answers()) {
                db.update("INSERT INTO accepted_answer(question_id, variant_no, answer_text) VALUES(?, ?, ?)",
                        id, ++variant, answer.strip());
            }
        }
    }

    void resolve(String teacher, long requestId) {
        int changed = db.update("""
                UPDATE review_request SET resolved_at = COALESCE(resolved_at, CURRENT_TIMESTAMP)
                 WHERE id = ? AND attempt_id IN (
                    SELECT a.id FROM learning_attempt a
                    JOIN lesson l ON a.lesson_id = l.id
                    JOIN academy_group g ON g.id = l.group_id
                    WHERE g.teacher_id = ?)
                """, requestId, users.idOf(teacher));
        if (changed == 0) throw new ResponseStatusException(NOT_FOUND, "Solicitud no encontrada.");
    }

    // Dos publicaciones simultáneas del mismo grupo deben recibir posiciones distintas.
    private int lockGroup(String teacher, long groupId) {
        return db.queryForList("""
                SELECT active_block FROM academy_group WHERE id = ? AND teacher_id = ? FOR UPDATE
                """, Integer.class, groupId, users.idOf(teacher)).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Clase no encontrada."));
    }

    private long nextId() {
        return db.queryForObject("SELECT academic_id.NEXTVAL FROM dual", Long.class);
    }
}
