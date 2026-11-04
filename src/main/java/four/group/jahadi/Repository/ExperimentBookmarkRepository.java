package four.group.jahadi.Repository;

import four.group.jahadi.Models.ExperimentBookmark;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import java.util.List;

public interface ExperimentBookmarkRepository extends MongoRepository<ExperimentBookmark, ObjectId> {
    List<ExperimentBookmark> findByUserIdOrderByCreatedAtDesc(ObjectId userId);
    @Query(value = "{user_id: ?0, _id: ?1}", delete = true)
    void removeByUserIdAndId(ObjectId userId, ObjectId id);
}
