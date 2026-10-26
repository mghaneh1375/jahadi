package four.group.jahadi.Repository;

import four.group.jahadi.DTO.dashboard.PerProvinceData;
import four.group.jahadi.DTO.dashboard.ProvinceGroupTrips;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Repository.Area.impl.GroupStatistics;
import four.group.jahadi.Repository.Area.impl.MonthlyTripCount;
import four.group.jahadi.Utility.JalaliCalendar;
import four.group.jahadi.Utility.Utility;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.stereotype.Repository;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class AdminTripsReportRepository {
    private final MongoTemplate mongoTemplate;

    public GroupStatistics allTrips(ObjectId groupId) {
        // Count trips before unwinding areas so trips still being configured are included.
        Document facets = new Document("tripCount", List.of(Document.parse("{ $count: 'count' }")))
                .append("areaCount", List.of(Document.parse("{ $unwind: '$areas' }"),
                        Document.parse("{ $match: { 'areas._id': { $exists: true, $ne: null } } }"),
                        Document.parse("{ $group: { _id: '$areas._id' } }"), Document.parse("{ $count: 'count' }")))
                .append("stateCount", geographyCount("state"))
                .append("cityCount", geographyCount("city"));
        Document projection = new Document("_id", 0);
        for (String field : List.of("tripCount", "areaCount", "stateCount", "cityCount")) {
            projection.append(field, new Document("$ifNull", Arrays.asList(
                    new Document("$arrayElemAt", List.of("$" + field + ".count", 0)), 0)));
        }
        List<Document> stages = new ArrayList<>();
        if (groupId != null) stages.add(new Document("$match", new Document("groups_with_access.group_id", groupId)));
        stages.add(new Document("$facet", facets));
        stages.add(new Document("$project", projection));
        return mongoTemplate.aggregate(aggregation(stages),
                "trip", GroupStatistics.class).getUniqueMappedResult();
    }

    public List<MonthlyTripCount> tripsPerMonth(String year, ObjectId groupId) {
        if (year != null) year = Utility.convertPersianDigits(year);
        if (year == null || !year.matches("^(13|14)\\d{2}$")) throw new InvalidFieldsException("سال نامعتبر است");
        int jalaliYear = Integer.parseInt(year);
        List<Object> boundaries = new ArrayList<>();
        for (int month = 0; month <= 12; month++) {
            boundaries.add(stored(jalaliDate(jalaliYear + month / 12, month % 12, 1).atStartOfDay()));
        }
        Document match = new Document("start_at", new Document("$gte", boundaries.get(0)).append("$lt", boundaries.get(12)));
        if (groupId != null) match.append("groups_with_access.group_id", groupId);
        List<Document> rows = mongoTemplate.aggregate(aggregation(List.of(
                new Document("$match", match),
                new Document("$bucket", new Document("groupBy", "$start_at").append("boundaries", boundaries)
                        .append("output", new Document("count", new Document("$sum", 1)))))), "trip", Document.class).getMappedResults();
        long[] counts = new long[12];
        for (Document row : rows) counts[boundaries.indexOf(row.get("_id"))] = ((Number) row.get("count")).longValue();
        List<MonthlyTripCount> result = new ArrayList<>();
        for (int month = 1; month <= 12; month++) result.add(new MonthlyTripCount(month, counts[month - 1]));
        return result;
    }

    public List<PerProvinceData> perProvinceTrips(String from, String to, ObjectId groupId) {
        LocalDate start = parseJalaliDate(from);
        LocalDate end = parseJalaliDate(to);
        if (end.isBefore(start)) throw new InvalidFieldsException("بازه تاریخ نامعتبر است");
        Document areaMatch = new Document("areas.start_at", new Document("$lt", stored(end.plusDays(1).atStartOfDay())))
                .append("areas.end_at", new Document("$gte", stored(start.atStartOfDay())))
                .append("areas.state", new Document("$type", "string").append("$ne", ""));
        List<Document> stages = new ArrayList<>();
        if (groupId != null) stages.add(new Document("$match", new Document("groups_with_access.group_id", groupId)));
        stages.add(Document.parse("{ $unwind: '$areas' }"));
        stages.add(new Document("$match", areaMatch));
        // A trip shared by groups, or with several areas in one province, contributes once.
        stages.add(Document.parse("{ $group: { _id: { province: '$areas.state', trip: '$_id' } } }"));
        stages.add(Document.parse("{ $group: { _id: '$_id.province', count: { $sum: 1 } } }"));
        stages.add(Document.parse("{ $project: { _id: 0, province: '$_id', count: 1 } }"));
        stages.add(Document.parse("{ $sort: { count: -1, province: 1 } }"));
        return mongoTemplate.aggregate(aggregation(stages), "trip", PerProvinceData.class).getMappedResults();
    }

    public List<ProvinceGroupTrips> provinceGroupTrips(String province, String from, String to, ObjectId groupId) {
        if (province == null || province.trim().isEmpty()) throw new InvalidFieldsException("استان نامعتبر است");
        LocalDate start = parseJalaliDate(from);
        LocalDate end = parseJalaliDate(to);
        if (end.isBefore(start)) throw new InvalidFieldsException("بازه تاریخ نامعتبر است");
        Object first = stored(start.atStartOfDay());
        Object last = stored(end.atTime(23, 59, 59));
        // Match the trip and area interval rules of the map's areasPerProvince report.
        Document tripMatch = overlappingInterval("", first, last);
        if (groupId != null) tripMatch.append("groups_with_access.group_id", groupId);
        Document groupAccessMatch = new Document("groups_with_access.group_id",
                groupId == null ? new Document("$type", "objectId") : groupId);
        return mongoTemplate.aggregate(aggregation(List.of(
                new Document("$match", tripMatch),
                Document.parse("{ $unwind: '$areas' }"),
                new Document("$match", overlappingInterval("areas.", first, last).append("areas.state", province)),
                Document.parse("{ $unwind: '$groups_with_access' }"),
                new Document("$match", groupAccessMatch),
                // Several matching areas or duplicate access entries still count as one trip per group.
                Document.parse("{ $group: { _id: { group: '$groups_with_access.group_id', trip: '$_id' } } }"),
                Document.parse("{ $group: { _id: '$_id.group', tripCount: { $sum: 1 } } }"),
                Document.parse("{ $lookup: { from: 'group', localField: '_id', foreignField: '_id', as: 'group' } }"),
                Document.parse("{ $unwind: '$group' }"),
                Document.parse("{ $project: { _id: 0, groupId: '$_id', groupName: { $ifNull: ['$group.deleted_name', '$group.name'] }, tripCount: 1 } }"),
                Document.parse("{ $sort: { tripCount: -1, groupName: 1, groupId: 1 } }"))),
                "trip", ProvinceGroupTrips.class).getMappedResults();
    }

    private Document overlappingInterval(String prefix, Object first, Object last) {
        return new Document("$or", List.of(
                new Document(prefix + "start_at", new Document("$lte", last))
                        .append(prefix + "end_at", new Document("$gte", first)),
                new Document(prefix + "start_at", new Document("$gte", first).append("$lte", last)),
                new Document(prefix + "end_at", new Document("$gte", first).append("$lte", last))));
    }

    private List<Document> geographyCount(String field) {
        return List.of(Document.parse("{ $unwind: '$areas' }"),
                new Document("$match", new Document("areas." + field, new Document("$type", "string").append("$ne", ""))),
                new Document("$group", new Document("_id", "$areas." + field)), Document.parse("{ $count: 'count' }"));
    }

    private LocalDate parseJalaliDate(String date) {
        if (date != null) date = Utility.convertPersianDigits(date);
        if (date == null || !date.matches("^(13|14)\\d{2}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])$"))
            throw new InvalidFieldsException("تاریخ نامعتبر است");
        String[] parts = date.split("-");
        LocalDate result = jalaliDate(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, Integer.parseInt(parts[2]));
        JalaliCalendar.YearMonthDate roundTrip = JalaliCalendar.gregorianToJalali(new JalaliCalendar.YearMonthDate(
                result.getYear(), result.getMonthValue() - 1, result.getDayOfMonth()));
        if (!date.equals(roundTrip.eigthDigitFormat("-"))) throw new InvalidFieldsException("تاریخ نامعتبر است");
        return result;
    }

    private LocalDate jalaliDate(int year, int month, int day) {
        JalaliCalendar.YearMonthDate gregorian = JalaliCalendar.jalaliToGregorian(new JalaliCalendar.YearMonthDate(year, month, day));
        return LocalDate.of(gregorian.getYear(), gregorian.getMonth() + 1, gregorian.getDate());
    }

    private Object stored(LocalDateTime date) {
        return mongoTemplate.getConverter().convertToMongoType(date);
    }

    private Aggregation aggregation(List<Document> stages) {
        List<AggregationOperation> operations = stages.stream().map(stage -> (AggregationOperation) context -> stage).collect(Collectors.toList());
        return Aggregation.newAggregation(operations);
    }
}
