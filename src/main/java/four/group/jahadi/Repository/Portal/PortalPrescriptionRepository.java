package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.PatientDrug;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalPrescriptionRepository extends MongoRepository<PatientDrug, ObjectId> {
  java.util.List<PatientDrug> findByPatientIdAndAreaId(ObjectId patientId, ObjectId areaId);
}
