package hn.yeff.media;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MediaGate {
    private final JdbcTemplate db;

    public MediaGate(JdbcTemplate db) { this.db = db; }

    public void requireWatched(long studentId, long lessonId) {
        int due = db.queryForObject("""
            SELECT COUNT(*) FROM lesson_video v WHERE v.lesson_id=? AND v.is_live=1
                AND NOT EXISTS (SELECT 1 FROM video_viewing w WHERE w.video_id=v.id AND w.student_id=?)
            """, Integer.class, lessonId, studentId);
        if (due > 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Abrí y completá el video introductorio antes de iniciar.");
    }
}
