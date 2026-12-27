package hn.yeff.academic;

import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api/teacher")
class ContentController {
    private final ClassroomService service;

    ContentController(ClassroomService service) {
        this.service = service;
    }

    @PostMapping("/groups/{group}/blocks")
    @ResponseStatus(NO_CONTENT)
    void create(Principal user, @PathVariable long group, @RequestBody @Valid Title title) {
        service.createBlock(user.getName(), group, title);
    }

    @PostMapping("/groups/{group}/blocks/{block}/rename")
    @ResponseStatus(NO_CONTENT)
    void rename(Principal user, @PathVariable long group, @PathVariable int block, @RequestBody @Valid Title title) {
        service.rename(user.getName(), group, block, title);
    }

    @PostMapping("/groups/{group}/blocks/{block}/activate")
    @ResponseStatus(NO_CONTENT)
    void activate(Principal user, @PathVariable long group, @PathVariable int block) {
        service.activate(user.getName(), group, block);
    }

    @PostMapping("/groups/{group}/blocks/{block}/archive")
    @ResponseStatus(NO_CONTENT)
    void archiveBlock(Principal user, @PathVariable long group, @PathVariable int block) {
        service.archiveBlock(user.getName(), group, block, true);
    }

    @PostMapping("/groups/{group}/blocks/{block}/restore")
    @ResponseStatus(NO_CONTENT)
    void restoreBlock(Principal user, @PathVariable long group, @PathVariable int block) {
        service.archiveBlock(user.getName(), group, block, false);
    }

    @PostMapping("/groups/{group}/policy")
    @ResponseStatus(NO_CONTENT)
    void policy(Principal user, @PathVariable long group, @RequestBody @Valid Policy policy) {
        service.policy(user.getName(), group, policy);
    }

    @GetMapping("/groups/{group}/blocks/{block}/lessons")
    List<CatalogEntry> catalog(Principal user, @PathVariable long group, @PathVariable int block) {
        return service.catalog(user.getName(), group, block);
    }

    @PostMapping("/groups/{group}/blocks/{block}/import")
    @ResponseStatus(NO_CONTENT)
    void importBatch(Principal user, @PathVariable long group, @PathVariable int block,
                     @RequestBody @Valid ImportBatch batch) {
        service.importBatch(user.getName(), group, block, batch);
    }

    @PostMapping("/groups/{group}/blocks/{block}/drafts")
    Created draft(Principal user, @PathVariable long group, @PathVariable int block, @RequestBody @Valid NewLesson content) {
        return service.draft(user.getName(), group, block, content);
    }

    @GetMapping("/lessons/{id}/draft")
    NewLesson edit(Principal user, @PathVariable long id) {
        return service.edit(user.getName(), id);
    }

    @PostMapping("/lessons/{id}/draft")
    @ResponseStatus(NO_CONTENT)
    void save(Principal user, @PathVariable long id, @RequestBody @Valid NewLesson content) {
        service.update(user.getName(), id, content);
    }

    @PostMapping("/lessons/{id}/publish")
    @ResponseStatus(NO_CONTENT)
    void publish(Principal user, @PathVariable long id) {
        service.release(user.getName(), id);
    }

    @GetMapping("/lessons/{id}/versions")
    List<Version> versions(Principal user, @PathVariable long id) {
        return service.versions(user.getName(), id);
    }

    @GetMapping("/lessons/{id}/versions/{version}")
    NewLesson version(Principal user, @PathVariable long id, @PathVariable int version) {
        return service.version(user.getName(), id, version);
    }

    @PostMapping("/lessons/{id}/move")
    @ResponseStatus(NO_CONTENT)
    void move(Principal user, @PathVariable long id, @RequestBody @Valid Move move) {
        service.move(user.getName(), id, move);
    }

    @PostMapping("/lessons/{id}/duplicate")
    Created duplicate(Principal user, @PathVariable long id, @RequestBody @Valid Destination destination) {
        return service.duplicate(user.getName(), id, destination);
    }

    @PostMapping("/lessons/{id}/archive")
    @ResponseStatus(NO_CONTENT)
    void archive(Principal user, @PathVariable long id) {
        service.archiveLesson(user.getName(), id, true);
    }

    @PostMapping("/lessons/{id}/restore")
    @ResponseStatus(NO_CONTENT)
    void restore(Principal user, @PathVariable long id) {
        service.archiveLesson(user.getName(), id, false);
    }
}
