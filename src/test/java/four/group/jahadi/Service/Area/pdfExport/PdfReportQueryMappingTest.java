package four.group.jahadi.Service.Area.pdfExport;

import four.group.jahadi.Models.ExternalReferralService;
import four.group.jahadi.Models.PatientDrug;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsDrugRepository;
import four.group.jahadi.Repository.ExternalReferralRepository;
import four.group.jahadi.Repository.TripRepository;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.convert.QueryMapper;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.Query;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PdfReportQueryMappingTest {
    private MongoMappingContext context;
    private QueryMapper mapper;
    private final ObjectId patientId = new ObjectId();
    private final ObjectId areaId = new ObjectId();

    @BeforeEach
    void setUp() {
        MongoCustomConversions conversions = new MongoCustomConversions(Collections.emptyList());
        context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
        mapper = new QueryMapper(converter);
    }

    @Test
    void serviceQueriesMapPatientAndAreaFieldsToStoredMongoNames() throws Exception {
        assertPatientScope(PatientsDrugRepository.class, PatientDrug.class);
        assertPatientScope(ExternalReferralRepository.class, ExternalReferralService.class);
    }

    @Test
    void areaLookupAndProjectionMapEmbeddedIdsToMongoIds() throws Exception {
        Query annotation = TripRepository.class.getMethod("findAreaNamesByAreaIds", List.class).getAnnotation(Query.class);
        Document query = mapper.getMappedObject(Document.parse(annotation.value()
                .replace("?0", "[{$oid: '" + areaId + "'}]")), context.getPersistentEntity(Trip.class));
        assertTrue(query.containsKey("areas._id"));
        assertEquals(Collections.singletonList(areaId), query.get("areas._id", Document.class).get("$in"));
        Document fields = mapper.getMappedFields(Document.parse(annotation.fields()), context.getPersistentEntity(Trip.class));
        assertTrue(fields.containsKey("areas._id"));
        assertTrue(fields.containsKey("areas.name"));
    }

    private void assertPatientScope(Class<?> repository, Class<?> model) throws Exception {
        Query annotation = repository.getMethod("findByPatientIdAndAreaIdIn", ObjectId.class, List.class).getAnnotation(Query.class);
        Document query = mapper.getMappedObject(Document.parse(annotation.value()
                .replace("?0", "{$oid: '" + patientId + "'}")
                .replace("?1", "[{$oid: '" + areaId + "'}]")), context.getPersistentEntity(model));
        assertEquals(patientId, query.get("patient_id"));
        assertEquals(Collections.singletonList(areaId), query.get("area_id", Document.class).get("$in"));
        assertEquals(2, query.size());
    }
}
