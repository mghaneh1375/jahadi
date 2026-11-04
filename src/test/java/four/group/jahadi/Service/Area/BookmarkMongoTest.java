package four.group.jahadi.Service.Area;
import com.mongodb.client.*;
import four.group.jahadi.DTO.ModuleForms.ExperimentalBatchDTO;
import four.group.jahadi.Enums.Experiment;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.AreaDrugsRepository;
import four.group.jahadi.Service.ExperimentBookmarkService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
@EnabledIfSystemProperty(named="pharmacy.mongoUri",matches="mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class BookmarkMongoTest {
 MongoClient client;MongoTemplate template;DrugBookmarkRepository drugs;AreaDrugsRepository inventory;ExperimentBookmarkService labs;
 final ObjectId owner=new ObjectId(),other=new ObjectId();
 @BeforeEach void setup() {
  client=MongoClients.create(System.getProperty("pharmacy.mongoUri"));template=new MongoTemplate(client,"bookmark_test_"+new ObjectId().toHexString());
  var factory=new MongoRepositoryFactory(template);
  drugs=factory.getRepository(DrugBookmarkRepository.class,mock(FilterableRepository.class));
  inventory=factory.getRepository(AreaDrugsRepository.class,mock(FilterableRepository.class));
  labs=new ExperimentBookmarkService(factory.getRepository(ExperimentBookmarkRepository.class));
 }
 @AfterEach void cleanup(){template.getDb().drop();client.close();}
 @Test void drugsRemainVisibleAndResolveDestinationInventory() {
  ObjectId drug=new ObjectId(),first=new ObjectId(),next=new ObjectId();
  var bookmark=drugs.insert(DrugBookmark.builder().userId(owner).drugId(drug).drugName("Synthetic").amount(2).build());
  assertEquals(1,drugs.findByUserIdAndAreaId(owner,next).size());
  var missing=drugs.findByUserIdAndAreaId(owner,next).get(0);assertEquals(bookmark.getId(),missing.getId());assertNull(missing.getAreaDrugId());
  inventory.insert(AreaDrugs.builder().areaId(first).drugId(drug).build());
  var target=inventory.insert(AreaDrugs.builder().areaId(next).drugId(drug).build());
  var found=drugs.findByUserIdAndAreaId(owner,next).get(0);assertNotNull(found.getAreaDrugId());assertEquals(target.getId(),found.getAreaDrugId());assertEquals(drug,found.getDrugId());assertEquals(2,found.getAmount());
  assertTrue(drugs.findByUserIdAndAreaId(other,next).isEmpty());
 }
 @Test void labOwnershipAndDeletion() {
  var dto=new ExperimentalBatchDTO();dto.setExperiments(List.of(Experiment.CBC,Experiment.TSH));dto.setDescription("Synthetic");
  var saved=labs.store(owner,dto);assertEquals(dto.getExperiments(),labs.list(owner).get(0).getExperiments());assertTrue(labs.list(other).isEmpty());
  labs.remove(other,saved.getId());assertEquals(1,labs.list(owner).size());labs.remove(owner,saved.getId());assertTrue(labs.list(owner).isEmpty());
 }
}
