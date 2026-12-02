package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.PortalAccount;
import org.bson.types.ObjectId;

public interface PortalAccountRepositoryCustom {
  PortalAccount changePassword(ObjectId id, String expectedPassword, String password);

  PortalAccount finishPasswordSetup(ObjectId id, String expectedPassword, String password);

  PortalAccount resetCredentials(ObjectId id, String expectedPassword, String password);
}
