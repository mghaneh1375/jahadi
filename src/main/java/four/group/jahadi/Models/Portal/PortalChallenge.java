package four.group.jahadi.Models.Portal;

import four.group.jahadi.Models.Model;
import java.util.Date;
import lombok.Getter;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Document("portal_challenges")
public class PortalChallenge extends Model {
  private ObjectId accountId;
  private String kind;
  private long expires;
  private boolean used;

  @org.springframework.data.mongodb.core.index.Indexed(expireAfterSeconds = 0)
  private Date expireAt;

  private String publicKey;
  private String name;
  private ObjectId keyId;
  private ObjectId registrationId;
  private ObjectId moduleId;
  private String recordId;
  private String consentText;
  private String patientName;
  private String nonce;
  private String payload;
}
