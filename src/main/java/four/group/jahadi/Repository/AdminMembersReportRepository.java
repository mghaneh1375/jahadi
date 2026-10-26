package four.group.jahadi.Repository;

import four.group.jahadi.Repository.Area.impl.GroupMembersReport;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.stereotype.Repository;
import org.bson.types.ObjectId;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class AdminMembersReportRepository {
    private final MongoTemplate mongoTemplate;

    public GroupMembersReport membersReport(LocalDateTime now, ObjectId groupId) {
        // Use the application's date converter, including its stored Tehran wall-clock convention.
        Object storedNow = mongoTemplate.getConverter().convertToMongoType(now);
        List<Document> attendance = new ArrayList<>();
        if (groupId != null) attendance.add(new Document("$match", new Document("groups_with_access.group_id", groupId)));
        attendance.addAll(Arrays.asList(
                Document.parse("{ $unwind: '$areas' }"),
                Document.parse("{ $match: { $expr: { $in: ['$$userId', { $ifNull: ['$areas.members', []] }] } } }"),
                new Document("$group", new Document("_id", null)
                        .append("count", new Document("$sum", 1))
                        .append("active", new Document("$max", new Document("$cond", Arrays.asList(
                                new Document("$and", Arrays.asList(
                                        new Document("$ne", Arrays.asList(new Document("$ifNull", Arrays.asList("$areas.start_at", null)), null)),
                                        new Document("$lte", Arrays.asList("$areas.start_at", storedNow)),
                                        new Document("$gte", Arrays.asList("$areas.end_at", storedNow)))),
                                1, 0)))))));

        List<Document> stages = new ArrayList<>();
        // Include every nondeleted Jahadgar globally, or only accounts attached to the selected group.
        Document userMatch = new Document("accesses", "JAHADI").append("remove_at", null);
        if (groupId != null) userMatch.append("group_id", groupId);
        stages.add(new Document("$match", userMatch));
        stages.add(new Document("$lookup", new Document("from", "trip")
                .append("let", new Document("userId", "$_id"))
                .append("pipeline", attendance).append("as", "attendance")));
        stages.add(Document.parse("{ $addFields: { "
                + "birthYear: { $convert: { input: { $arrayElemAt: [{ $split: [{ $convert: { input: '$birth_day', to: 'string', onError: '', onNull: '' } }, '/'] }, 0] }, to: 'int', onError: null, onNull: null } }, "
                + "totalTripsCount: { $add: [{ $max: [0, { $convert: { input: '$old_trips_count', to: 'int', onError: 0, onNull: 0 } }] }, { $ifNull: [{ $arrayElemAt: ['$attendance.count', 0] }, 0] }] }, "
                + "inActiveArea: { $ifNull: [{ $arrayElemAt: ['$attendance.active', 0] }, 0] } } }"));
        stages.add(Document.parse("{ $facet: { "
                + "totals: [{ $group: { _id: null, members: { $sum: 1 }, "
                + "menMembers: { $sum: { $cond: [{ $eq: ['$sex', 'MALE'] }, 1, 0] } }, "
                + "womenMembers: { $sum: { $cond: [{ $eq: ['$sex', 'FEMALE'] }, 1, 0] } }, "
                + "membersInTrip: { $sum: '$inActiveArea' } } }], "
                + "byFieldOfStudy: [{ $group: { _id: { $cond: [{ $in: [{ $ifNull: ['$field', ''] }, ['']] }, 'نامشخص', '$field'] }, count: { $sum: 1 } } }, "
                + "{ $project: { _id: 0, fieldOfStudy: '$_id', count: 1 } }, { $sort: { count: -1, fieldOfStudy: 1 } }], "
                + "byBirthDecade: [{ $match: { birthYear: { $ne: null } } }, "
                + "{ $group: { _id: { $multiply: [{ $floor: { $divide: ['$birthYear', 10] } }, 10] }, count: { $sum: 1 } } }, "
                + "{ $project: { _id: 0, decade: '$_id', count: 1 } }, { $sort: { decade: 1 } }], "
                + "byTripBucket: [" + tripBuckets() + "] } }"));
        stages.add(Document.parse("{ $project: { _id: 0, "
                + "members: { $ifNull: [{ $arrayElemAt: ['$totals.members', 0] }, 0] }, "
                + "menMembers: { $ifNull: [{ $arrayElemAt: ['$totals.menMembers', 0] }, 0] }, "
                + "womenMembers: { $ifNull: [{ $arrayElemAt: ['$totals.womenMembers', 0] }, 0] }, "
                + "membersInTrip: { $ifNull: [{ $arrayElemAt: ['$totals.membersInTrip', 0] }, 0] }, "
                + "groupStatisticsResult: { byFieldOfStudy: '$byFieldOfStudy', byBirthDecade: '$byBirthDecade', byTripBucket: '$byTripBucket' } } }"));

        List<AggregationOperation> operations = stages.stream()
                .map(stage -> (AggregationOperation) context -> stage).collect(Collectors.toList());
        GroupMembersReport report = mongoTemplate.aggregate(Aggregation.newAggregation(operations), "user", GroupMembersReport.class)
                .getUniqueMappedResult();
        report.setRefreshAt(now);
        return report;
    }

    private String tripBuckets() {
        // Keep the existing group dashboard's attendance buckets and Persian labels.
        int[] starts = {0, 1, 4, 11, 21, 31, 41, 51, 61, 71, 81, 91};
        String[] labels = {"۰ دوره‌ای", "۳ دوره‌ای", "۱۰ دوره‌ای", "۲۰ دوره‌ای", "۳۰ دوره‌ای", "۴۰ دوره‌ای",
                "۵۰ دوره‌ای", "۶۰ دوره‌ای", "۷۰ دوره‌ای", "۸۰ دوره‌ای", "۹۰ دوره‌ای", "۱۰۰ دوره‌ای"};
        List<String> branches = new ArrayList<>();
        for (int i = 0; i < starts.length; i++) {
            branches.add("{ case: { $eq: ['$_id', " + starts[i] + "] }, then: '" + labels[i] + "' }");
        }
        return "{ $bucket: { groupBy: '$totalTripsCount', boundaries: [0, 1, 4, 11, 21, 31, 41, 51, 61, 71, 81, 91, 101], default: 'other', output: { count: { $sum: 1 } } } }, "
                + "{ $addFields: { label: { $switch: { branches: [" + String.join(",", branches) + "], default: 'بیش از ۱۰۰ دوره' } } } }, "
                + "{ $sort: { _id: 1 } }, { $project: { _id: 0, label: 1, count: 1 } }";
    }
}
