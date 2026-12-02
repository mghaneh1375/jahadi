package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Dental.DentalRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalDentalRecordRepository extends MongoRepository<DentalRecord, String> {
  java.util.Optional<DentalRecord> findByRegistrationIdAndModuleId(
      String registrationId, String moduleId);
}
