package four.group.jahadi.Repository.Portal;

import four.group.jahadi.Models.Portal.*;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/** Index management only; patient data reads/writes use typed repositories. */
@Component
@RequiredArgsConstructor
public class PortalIndexes {
  private final MongoTemplate mongo;

  @javax.annotation.PostConstruct
  public void ensureIndexes() {
    mongo
        .indexOps(PortalChallenge.class)
        .ensureIndex(new Index().on("expireAt", Sort.Direction.ASC).expire(0, TimeUnit.SECONDS));
    mongo
        .indexOps(PortalReceipt.class)
        .ensureIndex(
            new Index()
                .on("accountId", Sort.Direction.ASC)
                .on("registrationId", Sort.Direction.ASC)
                .on("moduleId", Sort.Direction.ASC)
                .on("approvedAt", Sort.Direction.ASC));
    mongo
        .indexOps(PortalAccount.class)
        .ensureIndex(new Index().on("identifier", Sort.Direction.ASC).unique());
  }
}
