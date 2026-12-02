package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.PortalAccount;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalAccountRepository
    extends MongoRepository<PortalAccount, ObjectId>, PortalAccountRepositoryCustom {
  java.util.Optional<PortalAccount> findByIdentifier(String identifier);

  boolean existsByIdentifier(String identifier);
}
