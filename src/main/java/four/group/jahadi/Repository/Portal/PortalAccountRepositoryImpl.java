package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.PortalAccount;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.query.*;

@RequiredArgsConstructor
public class PortalAccountRepositoryImpl implements PortalAccountRepositoryCustom {
  private final MongoTemplate mongo;

  public PortalAccount changePassword(ObjectId id, String expectedPassword, String password) {
    return mongo.findAndModify(
        Query.query(Criteria.where("id").is(id).and("password").is(expectedPassword)),
        new Update().set("password", password).set("mustChange", false),
        FindAndModifyOptions.options().returnNew(true),
        PortalAccount.class);
  }

  public PortalAccount resetCredentials(ObjectId id, String expectedPassword, String password) {
    return mongo.findAndModify(
        Query.query(Criteria.where("id").is(id).and("password").is(expectedPassword)),
        new Update().set("password", password).set("mustChange", true),
        FindAndModifyOptions.options().returnNew(true),
        PortalAccount.class);
  }

  public PortalAccount finishPasswordSetup(ObjectId id, String expectedPassword, String password) {
    return mongo.findAndModify(
        Query.query(
            Criteria.where("id")
                .is(id)
                .and("password")
                .is(expectedPassword)
                .and("mustChange")
                .is(true)),
        new Update().set("password", password).set("mustChange", false),
        FindAndModifyOptions.options().returnNew(true),
        PortalAccount.class);
  }
}
