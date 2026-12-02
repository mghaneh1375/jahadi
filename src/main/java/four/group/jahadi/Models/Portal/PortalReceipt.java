package four.group.jahadi.Models.Portal;

import four.group.jahadi.Models.Model;
import lombok.Getter;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Document("portal_receipts")
public class PortalReceipt extends Model {
  private ObjectId accountId;
  private String kind;
  private long expires;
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
  private String signature;
  private String approvedAt;
}
