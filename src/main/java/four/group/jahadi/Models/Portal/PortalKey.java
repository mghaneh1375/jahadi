package four.group.jahadi.Models.Portal;

import four.group.jahadi.Models.Model;
import lombok.Getter;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Document("portal_keys")
public class PortalKey extends Model {
  private ObjectId accountId;
  private String publicKey;
  private String name;
  private boolean revoked;
}
