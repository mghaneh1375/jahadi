package four.group.jahadi.Routes.API.JahadgarAPIRoutes;

import four.group.jahadi.DTO.ModuleForms.ExperimentalBatchDTO;
import four.group.jahadi.Models.ExperimentBookmark;
import four.group.jahadi.Routes.Router;
import four.group.jahadi.Service.ExperimentBookmarkService;
import four.group.jahadi.Validator.ObjectIdConstraint;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import java.util.List;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/jahadgar/experiment/bookmarks")
public class JahadgarExperimentAPIRoutes extends Router {
    private final ExperimentBookmarkService service;
    @GetMapping
    public List<ExperimentBookmark> list(HttpServletRequest request) {
        return service.list(getId(request));
    }
    @PostMapping
    public ExperimentBookmark store(HttpServletRequest request, @RequestBody @Valid ExperimentalBatchDTO data) {
        return service.store(getId(request), data);
    }
    @DeleteMapping("/{id}")
    public void remove(HttpServletRequest request, @PathVariable @ObjectIdConstraint ObjectId id) {
        service.remove(getId(request), id);
    }
}
