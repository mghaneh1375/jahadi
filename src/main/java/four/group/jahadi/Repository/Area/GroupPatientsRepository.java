package four.group.jahadi.Repository.Area;

import four.group.jahadi.DTO.Patient.GroupPatientFilter;
import four.group.jahadi.Repository.Area.impl.GroupPatientAreaOption;
import four.group.jahadi.Repository.Area.impl.PatientAreaReport;
import four.group.jahadi.Repository.Area.impl.TripInfo;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class GroupPatientsRepository {
    private final MongoTemplate mongoTemplate;

    public PatientPage findPatients(ObjectId groupId, GroupPatientFilter filter, int skip, int limit, boolean needTotal) {
        if (groupId == null) return new PatientPage(Collections.emptyList(), needTotal ? 0L : null);
        List<Document> stages = new ArrayList<>();
        Document tripMatch = new Document("groups_with_access.group_id", groupId);
        if (filter.getTripId() != null) tripMatch.append("_id", filter.getTripId());
        stages.add(new Document("$match", tripMatch));
        stages.add(new Document("$unwind", "$areas"));
        Document areaMatch = new Document();
        if (filter.getAreaId() != null) areaMatch.append("areas._id", filter.getAreaId());
        if (hasText(filter.getCity())) areaMatch.append("areas.city", filter.getCity().trim());
        if (!areaMatch.isEmpty()) stages.add(new Document("$match", areaMatch));
        stages.add(new Document("$lookup", new Document("from", "patients_in_area")
                .append("localField", "areas._id").append("foreignField", "area_id").append("as", "registration")));
        stages.add(new Document("$unwind", "$registration"));
        stages.add(new Document("$lookup", new Document("from", "patient")
                .append("localField", "registration.patient_id").append("foreignField", "_id").append("as", "patientInfo")));
        stages.add(new Document("$unwind", "$patientInfo"));

        Document patientMatch = new Document();
        if (filter.getAgeType() != null) patientMatch.append("patientInfo.age_type", filter.getAgeType().name());
        if (filter.getSex() != null) patientMatch.append("patientInfo.sex", filter.getSex().name());
        if (hasText(filter.getName())) patientMatch.append("patientInfo.name", contains(filter.getName()));
        if (hasText(filter.getIdentifier())) patientMatch.append("patientInfo.identifier", contains(filter.getIdentifier()));
        if (hasText(filter.getSearch())) {
            Pattern search = contains(filter.getSearch());
            patientMatch.append("$or", Arrays.asList(new Document("patientInfo.name", search),
                    new Document("patientInfo.identifier", search), new Document("patientInfo.phone", search)));
        }
        if (!patientMatch.isEmpty()) stages.add(new Document("$match", patientMatch));

        Document accepted = new Document("$size", new Document("$filter",
                new Document("input", new Document("$ifNull", Arrays.asList("$registration.referrals", Collections.emptyList())))
                        .append("as", "referral").append("cond", new Document("$eq", Arrays.asList("$$referral.recepted", true)))));
        Document tripInfo = new Document("areaId", "$areas._id").append("areaName", "$areas.name")
                .append("tripName", "$name").append("city", "$areas.city");
        stages.add(new Document("$group", new Document("_id", "$registration.patient_id")
                .append("patientInfo", new Document("$first", "$patientInfo"))
                .append("tripInfo", new Document("$addToSet", tripInfo))
                .append("acceptedSections", new Document("$sum", accepted))
                .append("latestRegistration", new Document("$max", "$registration.created_at"))));

        // A unique patient ID resolves equal registration dates before paging.
        Document projection = new Document("_id", 0).append("acceptedSections", 1).append("tripInfo", 1);
        for (String field : Arrays.asList("_id", "name", "identifier", "identifier_type", "phone", "birth_date",
                "insurance", "patient_no", "age_type", "sex")) projection.append("patientInfo." + field, 1);
        List<Document> pageStages = Arrays.asList(
                new Document("$sort", new Document("latestRegistration", -1).append("_id", 1)),
                new Document("$skip", skip), new Document("$limit", limit), new Document("$project", projection));
        Document facet = new Document("patients", pageStages);
        if (needTotal) facet.append("totals", Collections.singletonList(new Document("$count", "total")));
        stages.add(new Document("$facet", facet));
        Document result = mongoTemplate.aggregate(aggregation(stages), "trip", Document.class).getUniqueMappedResult();
        if (result == null) return new PatientPage(Collections.emptyList(), needTotal ? 0L : null);
        List<PatientAreaReport> patients = result.getList("patients", Document.class).stream()
                .map(row -> mongoTemplate.getConverter().read(PatientAreaReport.class, row)).collect(Collectors.toList());
        Comparator<TripInfo> areaOrder = Comparator.comparing(TripInfo::getTripName, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(TripInfo::getAreaName, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(info -> String.valueOf(info.getAreaId()));
        patients.forEach(patient -> patient.getTripInfo().sort(areaOrder));
        Long total = null;
        if (needTotal) {
            List<Document> totals = result.getList("totals", Document.class);
            total = totals.isEmpty() ? 0L : ((Number) totals.get(0).get("total")).longValue();
        }
        return new PatientPage(patients, total);
    }

    public List<GroupPatientAreaOption> findFilterAreas(ObjectId groupId) {
        if (groupId == null) return Collections.emptyList();
        List<Document> stages = Arrays.asList(
                new Document("$match", new Document("groups_with_access.group_id", groupId)),
                new Document("$unwind", "$areas"),
                new Document("$project", new Document("_id", 0).append("areaId", "$areas._id")
                        .append("areaName", "$areas.name").append("tripName", "$name").append("city", "$areas.city")),
                new Document("$sort", new Document("tripName", 1).append("areaName", 1).append("areaId", 1)));
        return mongoTemplate.aggregate(aggregation(stages), "trip", GroupPatientAreaOption.class).getMappedResults();
    }

    private Aggregation aggregation(List<Document> stages) {
        return Aggregation.newAggregation(stages.stream()
                .map(stage -> (AggregationOperation) context -> stage).collect(Collectors.toList()));
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private Pattern contains(String value) {
        return Pattern.compile(Pattern.quote(value.trim()), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    @Getter
    @RequiredArgsConstructor
    public static class PatientPage {
        private final List<PatientAreaReport> patients;
        private final Long totalElements;
    }
}
