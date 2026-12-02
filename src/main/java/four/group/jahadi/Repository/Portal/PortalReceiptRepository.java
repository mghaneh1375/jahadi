package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.PortalReceipt;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalReceiptRepository extends MongoRepository<PortalReceipt, ObjectId> {
  java.util.List<PortalReceipt> findByAccountId(ObjectId accountId);

  java.util.Optional<PortalReceipt> findByIdAndAccountId(ObjectId id, ObjectId accountId);
}
