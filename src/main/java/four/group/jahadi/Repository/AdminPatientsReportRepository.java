package four.group.jahadi.Repository;

import four.group.jahadi.DTO.profile.AreaStat;
import four.group.jahadi.Repository.Area.impl.PatientStats;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class AdminPatientsReportRepository {
    private final MongoTemplate mongoTemplate;

    public PatientStats statistics(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId) {
        boolean filtered = moduleId != null || areaId != null || tripId != null || groupId != null;
        List<Document> stages = filtered ? registrationScope(moduleId, areaId, tripId, groupId) : new ArrayList<>();
        if (filtered) {
            // Apply registration/trip filters before deduplicating patients across areas.
            stages.add(Document.parse("{ $group: { _id: '$patient_id' } }"));
            stages.add(Document.parse("{ $lookup: { from: 'patient', localField: '_id', foreignField: '_id', as: 'patient' } }"));
            stages.add(Document.parse("{ $unwind: '$patient' }"));
            stages.add(Document.parse("{ $replaceRoot: { newRoot: '$patient' } }"));
        }
        stages.add(Document.parse("{ $facet: { "
                + "total: [{ $count: 'count' }], "
                + "male: [{ $match: { sex: 'MALE' } }, { $count: 'count' }], "
                + "female: [{ $match: { sex: 'FEMALE' } }, { $count: 'count' }], "
                + "child: [{ $match: { age_type: 'CHILD' } }, { $count: 'count' }], "
                + "adult: [{ $match: { age_type: 'ADULT' } }, { $count: 'count' }] } }"));
        Document projection = new Document("_id", 0);
        for (String field : List.of("total", "male", "female", "child", "adult")) {
            projection.append(field, new Document("$ifNull", List.of(new Document("$arrayElemAt", List.of("$" + field + ".count", 0)), 0)));
        }
        stages.add(new Document("$project", projection));
        return mongoTemplate.aggregate(aggregation(stages), filtered ? "patients_in_area" : "patient", PatientStats.class).getUniqueMappedResult();
    }

    public List<AreaStat> filterOptions(ObjectId groupId) {
        List<Document> stages = new ArrayList<>();
        if (groupId != null) stages.add(new Document("$match", new Document("groups_with_access.group_id", groupId)));
        stages.addAll(List.of(Document.parse("{ $unwind: '$areas' }"),
                Document.parse("{ $project: { _id: '$areas._id', name: '$areas.name', tripId: '$_id', tripName: '$name', "
                        + "moduleStats: { $map: { input: { $ifNull: ['$areas.modules', []] }, as: 'module', "
                        + "in: { _id: '$$module.module_id', name: '$$module.module_name' } } } } }"),
                Document.parse("{ $sort: { tripName: 1, name: 1, _id: 1 } }")));
        return mongoTemplate.aggregate(aggregation(stages), "trip", AreaStat.class).getMappedResults();
    }

    public List<Document> answerCounts(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId, Set<ObjectId> questionIds) {
        if (questionIds.isEmpty()) return List.of();
        List<Document> stages = registrationScope(moduleId, areaId, tripId, groupId);
        stages.add(Document.parse("{ $lookup: { from: 'patient', localField: 'patient_id', foreignField: '_id', as: 'patient' } }"));
        stages.add(Document.parse("{ $match: { 'patient.0': { $exists: true } } }"));
        stages.add(Document.parse("{ $unwind: '$referrals' }"));
        stages.add(new Document("$match", new Document("referrals.module_id", moduleId)));
        stages.add(Document.parse("{ $unwind: '$referrals.forms' }"));
        stages.add(Document.parse("{ $unwind: '$referrals.forms.answers' }"));
        stages.add(new Document("$match", new Document("referrals.forms.answers.question_id", new Document("$in", new ArrayList<>(questionIds)))));
        stages.add(Document.parse("{ $unwind: '$referrals.forms.answers.answer' }"));
        stages.add(Document.parse("{ $group: { _id: { questionId: '$referrals.forms.answers.question_id', answer: '$referrals.forms.answers.answer' }, count: { $sum: 1 } } }"));
        stages.add(Document.parse("{ $project: { _id: 0, questionId: '$_id.questionId', answer: '$_id.answer', count: 1 } }"));
        return mongoTemplate.aggregate(aggregation(stages), "patients_in_area", Document.class).getMappedResults();
    }

    private List<Document> registrationScope(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId) {
        List<Document> stages = new ArrayList<>();
        Document match = new Document();
        if (areaId != null) match.append("area_id", areaId);
        if (moduleId != null) match.append("referrals.module_id", moduleId);
        if (!match.isEmpty()) stages.add(new Document("$match", match));
        if (tripId != null || groupId != null) {
            stages.add(Document.parse("{ $lookup: { from: 'trip', localField: 'area_id', foreignField: 'areas._id', as: 'trip' } }"));
            Document tripMatch = new Document();
            if (tripId != null) tripMatch.append("trip._id", tripId);
            if (groupId != null) tripMatch.append("trip.groups_with_access.group_id", groupId);
            stages.add(new Document("$match", tripMatch));
        }
        return stages;
    }

    private Aggregation aggregation(List<Document> stages) {
        List<AggregationOperation> operations = stages.stream().map(stage -> (AggregationOperation) context -> stage).collect(Collectors.toList());
        return Aggregation.newAggregation(operations);
    }
}
