package four.group.jahadi.Service;

import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.client.*;
import four.group.jahadi.Models.Portal.*;
import four.group.jahadi.Repository.Portal.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.*;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;

@EnabledIfSystemProperty(named = "backend.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class PortalRepositoryWiringTest {
  @Configuration
  @EnableMongoRepositories(basePackageClasses = PortalAccountRepository.class)
  @Import(PortalIndexes.class)
  static class Config {}

  @Test
  void springDiscoversAtomicFragmentsAndIndexes() {
    try (MongoClient client = MongoClients.create(System.getProperty("backend.mongoUri"));
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
      MongoTemplate mongo =
          new MongoTemplate(
              client, "portal_wiring_" + UUID.randomUUID().toString().replace("-", ""));
      try {
        context.registerBean(MongoTemplate.class, () -> mongo);
        context.register(Config.class);
        context.refresh();
        PortalAccountRepository accounts = context.getBean(PortalAccountRepository.class);
        PortalAccount account = new PortalAccount();
        account.createId();
        account.setIdentifier("synthetic-wiring");
        account.setPassword("old");
        accounts.insert(account);
        assertFalse(accounts.changePassword(account.getId(), "old", "new").isMustChange());
        assertNull(accounts.changePassword(account.getId(), "old", "stale"));
        assertTrue(
            accounts
                .resetCredentials(account.getId(), "new", "reset")
                .isMustChange());
        assertTrue(
            mongo.indexOps(PortalChallenge.class).getIndexInfo().stream()
                .anyMatch(i -> i.getName().equals("expireAt_1")));
      } finally {
        mongo.getDb().drop();
      }
    }
  }
}
