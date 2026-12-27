package hn.yeff.academic;

import hn.yeff.identity.UserService;
import java.util.List;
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
    private final Publications publications;

    ClassroomService(JdbcTemplate db, UserService users, Publications publications) {
        this.publications = publications;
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
        insertLesson(groupId, block, lesson, true);
    }

    void createBlock(String teacher, long group, Title title) {
        lockGroup(teacher, group);
        int number = db.queryForObject("SELECT MAX(block_no) + 1 FROM class_block WHERE group_id = ?", Integer.class, group);
        db.update("INSERT INTO class_block(group_id, block_no, title) VALUES(?, ?, ?)", group, number, title.title().strip());
    }

    void rename(String teacher, long group, int block, Title title) {
        lockGroup(teacher, group);
        if (db.update("UPDATE class_block SET title = ? WHERE group_id = ? AND block_no = ?",
                title.title().strip(), group, block) == 0) throw missing();
    }

    void activate(String teacher, long group, int block) {
        lockGroup(teacher, group);
        requireBlock(group, block, true);
        db.update("UPDATE academy_group SET active_block = ? WHERE id = ?", block, group);
    }

    void archiveBlock(String teacher, long group, int block, boolean archive) {
        int active = lockGroup(teacher, group);
        if (active == block && archive) throw conflict("Activá otro bloque antes de archivar el actual.");
        if (db.update("UPDATE class_block SET archived = ? WHERE group_id = ? AND block_no = ?",
                archive ? 1 : 0, group, block) == 0) throw missing();
    }

    void policy(String teacher, long group, Policy policy) {
        lockGroup(teacher, group);
        db.update("UPDATE academy_group SET enforce_exit = ? WHERE id = ?", policy.enforceExit() ? 1 : 0, group);
    }

    List<CatalogEntry> catalog(String teacher, long group, int block) {
        lockGroup(teacher, group);
        requireBlock(group, block, false);
        return db.query("""
                SELECT l.id, l.title, l.display_order, l.current_version, d.lesson_id, l.archived
                FROM lesson l LEFT JOIN lesson_draft d ON d.lesson_id = l.id
                WHERE l.group_id = ? AND l.block_no = ? ORDER BY l.display_order
                """, (rs,row) -> new CatalogEntry(rs.getLong(1), rs.getString(2), rs.getInt(3),
                rs.getInt(4), rs.getObject(5) != null, rs.getInt(6) == 1), group, block);
    }

    Created draft(String teacher, long group, int block, NewLesson draft) {
        lockGroup(teacher, group);
        requireBlock(group, block, true);
        return new Created(insertLesson(group, block, draft, false));
    }

    void importBatch(String teacher, long group, int block, ImportBatch batch) {
        lockGroup(teacher, group);
        requireBlock(group, block, true);
        for (var content : batch.lessons()) insertLesson(group, block, content, batch.publish());
    }

    private long insertLesson(long group, int block, NewLesson content, boolean publish) {
        if (publish) publications.validate(content);
        int slot = db.queryForObject("""
                SELECT COALESCE(MAX(lesson_no), 0) + 1 FROM lesson WHERE group_id = ? AND block_no = ?
                """, Integer.class, group, block);
        if (slot > 30) throw conflict("Hay 30 sesiones contando los borradores y el archivo. Editá una de ellas.");
        long id = nextId();
        db.update("""
                INSERT INTO lesson(id, group_id, block_no, lesson_no, display_order, title, batch_size, current_version)
                VALUES(?, ?, ?, ?, ?, ?, ?, 0)
                """, id, group, block, slot, slot, content.title().strip(), content.questionsPerAttempt());
        if (publish) publications.publish(id, 1, content);
        else publications.saveDraft(id, content);
        return id;
    }

    NewLesson edit(String teacher, long id) {
        var lesson = owned(teacher, id);
        return publications.draft(id).orElseGet(() -> publications.load(id, lesson.version()));
    }

    void update(String teacher, long id, NewLesson content) {
        var lesson = writable(teacher, id);
        publications.saveDraft(id, content);
        if (lesson.version() == 0) db.update("UPDATE lesson SET title = ? WHERE id = ?", content.title().strip(), id);
    }

    void release(String teacher, long id) {
        var lesson = writable(teacher, id);
        var draft = publications.draft(id).orElseThrow(() -> conflict("Guardá un borrador antes de publicar."));
        publications.validate(draft);
        publications.publish(id, lesson.version() + 1, draft);
        db.update("DELETE FROM lesson_draft WHERE lesson_id = ?", id);
    }

    List<Version> versions(String teacher, long id) {
        owned(teacher, id);
        return db.query("SELECT version_no, title FROM lesson_release WHERE lesson_id = ? ORDER BY version_no DESC",
                (rs,row) -> new Version(rs.getInt(1), rs.getString(2)), id);
    }

    NewLesson version(String teacher, long id, int version) {
        owned(teacher, id);
        return publications.load(id, version);
    }

    Created duplicate(String teacher, long id, Destination destination) {
        var copy = edit(teacher, id);
        return draft(teacher, destination.groupId(), destination.blockNo(), copy);
    }

    void archiveLesson(String teacher, long id, boolean archive) {
        var lesson = owned(teacher, id);
        lockGroup(teacher, lesson.group());
        requireBlock(lesson.group(), lesson.block(), true);
        db.update("UPDATE lesson SET archived = ? WHERE id = ?", archive ? 1 : 0, id);
    }

    void move(String teacher, long id, Move where) {
        var lesson = writable(teacher, id);
        var ids = db.queryForList("""
                SELECT id FROM lesson WHERE group_id = ? AND block_no = ? ORDER BY display_order
                """, Long.class, lesson.group(), lesson.block());
        if (where.position() > ids.size()) throw new ResponseStatusException(BAD_REQUEST, "Posición fuera del bloque.");
        ids.remove(Long.valueOf(id));
        ids.add(where.position() - 1, id);
        int order = 0;
        for (long item : ids) db.update("UPDATE lesson SET display_order = ? WHERE id = ?", ++order, item);
    }

    private record Owned(long group, int block, int version, boolean archived) {}

    private Owned owned(String teacher, long id) {
        return db.query("""
                SELECT l.group_id, l.block_no, l.current_version, l.archived
                  FROM lesson l JOIN academy_group g ON g.id = l.group_id WHERE l.id = ? AND g.teacher_id = ?
                """, (rs,row) -> new Owned(rs.getLong(1), rs.getInt(2), rs.getInt(3), rs.getInt(4) == 1),
                id, users.idOf(teacher)).stream().findFirst().orElseThrow(ClassroomService::missing);
    }

    private Owned writable(String teacher, long id) {
        var source = owned(teacher, id);
        lockGroup(teacher, source.group());
        requireBlock(source.group(), source.block(), true);
        db.queryForObject("SELECT id FROM lesson WHERE id = ? FOR UPDATE", Long.class, id);
        var latest = owned(teacher, id);
        if (latest.archived()) throw conflict("Restaurá la sesión antes de modificarla.");
        return latest;
    }

    private void requireBlock(long group, int block, boolean editable) {
        var archived = db.queryForList("SELECT archived FROM class_block WHERE group_id = ? AND block_no = ?",
                Integer.class, group, block).stream().findFirst().orElseThrow(ClassroomService::missing);
        if (editable && archived == 1) throw conflict("Primero restaurá el bloque.");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Bloque o sesión no disponible.");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(CONFLICT, message);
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
