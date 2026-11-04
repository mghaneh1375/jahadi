package four.group.jahadi.Service;

import four.group.jahadi.DTO.ModuleForms.ExperimentalBatchDTO;
import four.group.jahadi.Models.ExperimentBookmark;
import four.group.jahadi.Repository.ExperimentBookmarkRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExperimentBookmarkService {
    private final ExperimentBookmarkRepository repository;
    public List<ExperimentBookmark> list(ObjectId userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId);
    }
    public ExperimentBookmark store(ObjectId userId, ExperimentalBatchDTO data) {
        ExperimentBookmark bookmark = new ExperimentBookmark();
        bookmark.setUserId(userId);
        bookmark.setExperiments(new ArrayList<>(data.getExperiments()));
        bookmark.setDescription(data.getDescription());
        return repository.insert(bookmark);
    }
    public void remove(ObjectId userId, ObjectId id) {
        repository.removeByUserIdAndId(userId, id);
    }
}
