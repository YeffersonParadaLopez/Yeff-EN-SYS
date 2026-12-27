package hn.yeff.media;

import hn.yeff.identity.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Principal;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@RestController
class VideoController {
    private final JdbcTemplate db;
    private final UserService users;
    private final BunnyStream bunny;
    private final Path media;
    private static final int CHUNK = 4 * 1024 * 1024;
    private static final String TEACHER = "/api/teacher/lessons/{lesson}/video";
    private static final String STUDENT = "/api/student/lessons/{lesson}/video";

    VideoController(JdbcTemplate db, UserService users, BunnyStream bunny,
                    @Value("${yeff.media-dir:./data/videos}") String folder) {
        this.db = db;
        this.users = users;
        this.bunny = bunny;
        this.media = Path.of(folder).toAbsolutePath().normalize();
    }

    record Upload(@NotBlank @Size(max=200) @Pattern(regexp="(?i).+\\.mp4") String name,
                  @Min(16) @Max(4294967296L) long size,
                  @NotBlank @Pattern(regexp="[a-f0-9]{64}") String fingerprint) {}
    record Ticket(String id, String provider, long offset, Map<String,String> headers) {}
    record Clip(String id, String provider, String name, String state, boolean live,
                long size, long uploaded, String url, boolean watched) {}
    private record Source(String id, String provider, String remote, String name, String state,
                          boolean live, long bytes, long offset, String fingerprint) {}

    private long authorize(Principal auth, long lesson, boolean teacher, boolean lock) {
        long user = users.idOf(auth.getName());
        String sql = """
            SELECT l.id FROM lesson l JOIN academy_group g ON g.id=l.group_id WHERE l.id=? AND
            """ + (teacher ? "g.teacher_id=?" : """
            g.active_block=l.block_no AND l.archived=0 AND l.current_version>0
            AND EXISTS(SELECT 1 FROM enrollment e WHERE e.group_id=g.id AND e.student_id=?)
            """) + (lock ? " FOR UPDATE" : "");
        if (db.queryForList(sql, Long.class, lesson, user).isEmpty()) throw missing();
        return user;
    }

    private List<Source> sources(long lesson) {
        return db.query("""
            SELECT id,provider,remote_id,file_label,state,is_live,byte_count,uploaded,fingerprint
            FROM lesson_video WHERE lesson_id=? AND state<>'SUPERSEDED' ORDER BY created_at DESC
            """, (r,n) -> new Source(r.getString(1),r.getString(2),r.getString(3),r.getString(4),
                r.getString(5),r.getInt(6)==1,r.getLong(7),r.getLong(8),r.getString(9)),lesson);
    }

    private Source find(long lesson, String id) {
        return sources(lesson).stream().filter(s -> s.id.equals(id)).findFirst().orElseThrow(VideoController::missing);
    }

    @GetMapping(TEACHER)
    List<Clip> preview(Principal principal,@PathVariable long lesson) {
        authorize(principal,lesson,true,false);
        return sources(lesson).stream().map(s -> clip(s,lesson,null)).toList();
    }

    @GetMapping(STUDENT)
    List<Clip> play(Principal principal,@PathVariable long lesson) {
        long user = authorize(principal,lesson,false,false);
        return sources(lesson).stream().filter(Source::live).map(s -> clip(s,lesson,user)).toList();
    }

    private Clip clip(Source s,long lesson,Long student) {
        String url = null;
        if ("READY".equals(s.state)) {
            String role = student == null ? "teacher" : "student";
            url = s.remote == null ? "/api/" + role + "/lessons/" + lesson + "/video/" + s.id + "/file"
                    : bunny.embed(s.remote);
        }
        boolean watched = student != null && db.queryForObject(
                "SELECT COUNT(*) FROM video_viewing WHERE video_id=? AND student_id=?",
                Integer.class,s.id,student)>0;
        return new Clip(s.id,s.provider,s.name,s.state,s.live,s.bytes,s.offset,url,watched);
    }

    @PostMapping(TEACHER + "/init")
    @Transactional
    Ticket init(Principal principal,@PathVariable long lesson,@RequestBody @Valid Upload upload) {
        authorize(principal,lesson,true,true);
        String provider = bunny.enabled() ? "BUNNY" : "LOCAL";
        for (Source prior : sources(lesson)) {
            if (prior.state.equals("UPLOADING") && prior.fingerprint.equals(upload.fingerprint)
                    && prior.bytes == upload.size && provider.equals(prior.provider)) {
                return ticket(prior);
            }
        }
        String id = UUID.randomUUID().toString();
        String remote = bunny.enabled() ? bunny.create("Lección " + lesson + " · " + id) : null;
        db.update("UPDATE lesson_video SET state='SUPERSEDED' WHERE lesson_id=? AND is_live=0",lesson);
        db.update("""
            INSERT INTO lesson_video(id,lesson_id,provider,remote_id,file_label,byte_count,state,fingerprint)
            VALUES(?,?,?,?,?,?,'UPLOADING',?)
            """,id,lesson,provider,remote,upload.name,upload.size,upload.fingerprint);
        return ticket(find(lesson,id));
    }

    private Ticket ticket(Source s) {
        return new Ticket(s.id,s.provider,s.offset,s.remote==null ? Map.of() : bunny.uploadHeaders(s.remote));
    }

    @PostMapping(value=TEACHER + "/{id}/part",consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Transactional(rollbackFor=IOException.class)
    Map<String,Long> append(Principal principal,@PathVariable long lesson,@PathVariable String id,
                            @RequestParam long offset,HttpServletRequest request) throws IOException {
        authorize(principal,lesson,true,true);
        Source s = find(lesson,id);
        if (!s.state.equals("UPLOADING") || s.remote!=null || s.offset!=offset) throw conflict();
        if (request.getContentLengthLong()>CHUNK) throw new ResponseStatusException(PAYLOAD_TOO_LARGE);
        byte[] chunk = request.getInputStream().readNBytes(CHUNK+1);
        if (chunk.length==0 || chunk.length>CHUNK || offset+chunk.length>s.bytes) throw conflict();
        if (offset==0 && (chunk.length<12 || chunk[4]!='f' || chunk[5]!='t' || chunk[6]!='y' || chunk[7]!='p')) {
            throw new ResponseStatusException(BAD_REQUEST,"El archivo no parece un MP4.");
        }
        Files.createDirectories(media);
        try (var target = new RandomAccessFile(file(s).toFile(), "rw")) {
            if (target.length()<offset) throw conflict();
            target.seek(offset);
            target.write(chunk);
            target.setLength(offset+chunk.length);
        }
        long next = offset+chunk.length;
        db.update("UPDATE lesson_video SET uploaded=?,state=? WHERE id=?",next,
                next==s.bytes ? "READY":"UPLOADING",id);
        return Map.of("offset",next);
    }

    @PostMapping(TEACHER + "/{id}/sync")
    @Transactional
    Clip sync(Principal auth,@PathVariable long lesson,@PathVariable String id) {
        authorize(auth,lesson,true,true);
        Source s = find(lesson,id);
        if (s.remote!=null && !s.live && !s.state.equals("READY")) {
            String state = bunny.status(s.remote);
            db.update("UPDATE lesson_video SET state=?,uploaded=byte_count WHERE id=?",state,id);
        }
        return clip(find(lesson,id),lesson,null);
    }

    @PostMapping(TEACHER + "/{id}/publish")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void publish(Principal auth,@PathVariable long lesson,@PathVariable String id) {
        authorize(auth,lesson,true,true);
        Source s = find(lesson,id);
        if (!s.state.equals("READY")) throw conflict();
        if (s.live) return;
        db.update("UPDATE lesson_video SET is_live=0,state='SUPERSEDED' WHERE lesson_id=? AND is_live=1",lesson);
        db.update("UPDATE lesson_video SET is_live=1 WHERE id=?",id);
    }

    @PostMapping(STUDENT + "/{id}/watched")
    @ResponseStatus(NO_CONTENT)
    @Transactional
    void mark(Principal auth,@PathVariable long lesson,@PathVariable String id) {
        long user=authorize(auth,lesson,false,true);
        if (!find(lesson,id).live) throw missing();
        if (db.queryForObject("SELECT COUNT(*) FROM video_viewing WHERE video_id=? AND student_id=?",
                Integer.class,id,user)==0)
            db.update("INSERT INTO video_viewing(video_id,student_id) VALUES(?,?)",id,user);
    }

    @GetMapping(TEACHER + "/{id}/file")
    ResponseEntity<FileSystemResource> fileTeacher(Principal auth,@PathVariable long lesson,@PathVariable String id) {
        authorize(auth,lesson,true,false);
        return stream(find(lesson,id));
    }

    @GetMapping(STUDENT + "/{id}/file")
    ResponseEntity<FileSystemResource> fileStudent(Principal auth,@PathVariable long lesson,@PathVariable String id) {
        authorize(auth,lesson,false,false);
        Source s=find(lesson,id);
        if (!s.live) throw missing();
        return stream(s);
    }

    private Path file(Source source) { return media.resolve(UUID.fromString(source.id) + ".mp4"); }

    private ResponseEntity<FileSystemResource> stream(Source s) {
        if (s.remote!=null || !s.state.equals("READY") || !Files.isRegularFile(file(s))) throw missing();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType("video/mp4"))
                .body(new FileSystemResource(file(s)));
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND,"El video o la sesión no están disponibles.");
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(CONFLICT,"La carga cambió. Volvé a seleccionar el archivo para continuar.");
    }
}
