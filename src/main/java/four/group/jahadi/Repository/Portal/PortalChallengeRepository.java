package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.PortalChallenge;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalChallengeRepository extends MongoRepository<PortalChallenge, ObjectId> {
  java.util.Optional<PortalChallenge> findByIdAndAccountId(ObjectId id, ObjectId accountId);

  void deleteByAccountIdAndUsedFalse(ObjectId accountId);
}
