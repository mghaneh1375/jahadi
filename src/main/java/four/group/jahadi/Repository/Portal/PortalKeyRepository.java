package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.PortalKey;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalKeyRepository extends MongoRepository<PortalKey, ObjectId> {
  java.util.List<PortalKey> findByAccountId(ObjectId accountId);

  java.util.Optional<PortalKey> findByIdAndAccountIdAndRevokedFalse(
      ObjectId id, ObjectId accountId);
}
