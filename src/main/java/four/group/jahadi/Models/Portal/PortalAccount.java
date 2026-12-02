package four.group.jahadi.Models.Portal;

import four.group.jahadi.Models.Model;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Document("portal_accounts")
public class PortalAccount extends Model {
  private String identifier;
  private String password;
  private boolean mustChange = true;
}
