package hn.yeff.academic;

import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api/teacher")
class TeacherController {
    private final ClassroomService classrooms;
    private final AcademicQueries queries;

    TeacherController(ClassroomService classrooms, AcademicQueries queries) {
        this.classrooms = classrooms;
        this.queries = queries;
    }

    @GetMapping(value = "/template", produces = MediaType.APPLICATION_JSON_VALUE)
    byte[] template() throws IOException {
        return new ClassPathResource("plantilla.json").getContentAsByteArray();
    }

    @GetMapping("/groups")
    List<Group> dashboard(Principal principal) {
        return queries.groups(principal.getName());
    }

    @PostMapping("/groups")
    @ResponseStatus(NO_CONTENT)
    void create(Principal principal, @RequestBody @Valid NewGroup group) {
        classrooms.create(principal.getName(), group);
    }

    @PostMapping("/groups/{id}/students")
    @ResponseStatus(NO_CONTENT)
    void enroll(Principal principal, @PathVariable long id, @RequestBody @Valid NewStudent student) {
        classrooms.enroll(principal.getName(), id, student);
    }

    @PostMapping("/groups/{id}/lessons")
    @ResponseStatus(NO_CONTENT)
    void publish(Principal principal, @PathVariable long id, @RequestBody @Valid NewLesson lesson) {
        classrooms.publish(principal.getName(), id, lesson);
    }

    @PostMapping("/reviews/{id}/resolve")
    @ResponseStatus(NO_CONTENT)
    void resolve(Principal principal, @PathVariable long id) {
        classrooms.resolve(principal.getName(), id);
    }
}
