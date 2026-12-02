package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Dental.DentalImage;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PortalDentalImageRepository extends MongoRepository<DentalImage, String> {}
