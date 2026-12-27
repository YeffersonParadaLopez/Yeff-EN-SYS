package hn.yeff.identity;

import java.security.Principal;
import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/teacher")
class AccessController {
    private final AccessService access;
    private final AccessLog events;
    private final UserService users;

    AccessController(AccessService access, AccessLog events, UserService users) {
        this.access = access;
        this.events = events;
        this.users = users;
    }

    @GetMapping("/groups/{group}/access")
    List<AccessService.Entry> list(Principal teacher, @PathVariable long group) {
        return access.roster(teacher.getName(), group);
    }

    @GetMapping("/access/events")
    List<AccessLog.Event> ownEvents(Principal teacher) {
        return events.recent(users.idOf(teacher.getName()));
    }

    @GetMapping("/groups/{group}/access/{student}/events")
    List<AccessLog.Event> events(Principal teacher, @PathVariable long group, @PathVariable long student) {
        return access.history(teacher.getName(), group, student);
    }

    @PostMapping("/groups/{group}/access/{student}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(Principal teacher, @PathVariable long group, @PathVariable long student,
                @RequestBody @Valid AccessService.Change change) {
        access.change(teacher.getName(), group, student, change);
    }
}
