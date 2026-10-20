package four.group.jahadi.Service;

import four.group.jahadi.Enums.Access;
import four.group.jahadi.Exception.ConflictException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Models.Activation;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.AreaDates;
import four.group.jahadi.Models.Group;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.GroupRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Security.JwtTokenBlacklist;
import four.group.jahadi.Utility.Utility;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupDeletionService {
    private final GroupRepository groups;
    private final UserRepository users;
    private final TripRepository trips;
    private final MongoTemplate mongo;
    private final CacheManager cacheManager;
    private final JwtTokenBlacklist blacklist;

    public synchronized void remove(ObjectId groupId) {
        Group group = groups.findById(groupId).orElseThrow(InvalidIdException::new);
        if (group.getRemoveAt() != null) return;

        LocalDateTime now = LocalDateTime.now(Utility.tehranZoneId);
        if (trips.findFullByGroupId(groupId).stream().anyMatch(trip -> hasActiveWork(trip, now))) {
            throw new ConflictException("این گروه دارای اردو یا منطقه فعال است و امکان حذف آن وجود ندارد");
        }
        User owner = group.getOwner() == null ? null : users.findById(group.getOwner()).orElse(null);
        if (owner != null && ((owner.getAccesses() != null && owner.getAccesses().contains(Access.ADMIN)) ||
                groups.existsUndeletedByOwnerAndIdNot(owner.getId(), groupId))) {
            throw new ConflictException("حساب مسئول این گروه به مدیر سامانه یا گروه دیگری تعلق دارد و قابل حذف نیست");
        }

        if (owner != null) {
            // Clear activation records before releasing identifiers with unique placeholders.
            List<Criteria> activationMatches = new ArrayList<>();
            activationMatches.add(Criteria.where("user._id").is(owner.getId()));
            for (String field : List.of("phone", "nid")) {
                String value = field.equals("phone") ? owner.getPhone() : owner.getNid();
                if (value != null && !value.isEmpty()) {
                    activationMatches.add(Criteria.where(field).is(value));
                    activationMatches.add(Criteria.where("user." + (field.equals("nid") ? "NID" : field)).is(value));
                }
            }
            mongo.remove(new Query(new Criteria().orOperator(activationMatches.toArray(new Criteria[0]))), Activation.class);
            mongo.updateFirst(Query.query(Criteria.where("id").is(owner.getId())), new Update()
                    .set("removeAt", owner.getRemoveAt() == null ? now : owner.getRemoveAt())
                    .set("nid", "deleted-nid-" + owner.getId()).set("phone", "deleted-phone-" + owner.getId())
                    .unset("password").unset("tempCode").unset("tempCodeExp"), User.class);
        }
        Criteria membership = Criteria.where("groupId").is(groupId);
        if (owner != null) membership = membership.and("id").ne(owner.getId());
        mongo.updateMulti(Query.query(membership), new Update().set("groupId", null).set("groupName", null), User.class);
        mongo.updateFirst(Query.query(Criteria.where("id").is(groupId).and("removeAt").is(null)), new Update()
                .set("deletedName", group.getName()).set("name", "deleted-group-" + groupId)
                .set("removeAt", now).set("isActive", false), Group.class);

        blacklist.revokeGroup(groupId);
        if (owner != null) blacklist.revokeUser(owner.getId());

        for (String name : List.of("user", "groupStatisticData", "group-members-report", "admin-members-report",
                "groupsWithActiveTrip", "regionMembers", "modules", "tabs", "groupWareHouseAccesses", "groupExternalReferralAccesses")) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) cache.clear();
        }
    }

    static boolean hasActiveWork(Trip trip, LocalDateTime now) {
        if (containsNow(trip.getStartAt(), trip.getEndAt(), now)) return true;
        if (trip.getAreas() == null) return false;
        for (Area area : trip.getAreas()) {
            if (containsNow(area.getStartAt(), area.getEndAt(), now)) return true;
            if (area.getDates() != null && !area.getDates().isEmpty()) {
                AreaDates latest = area.getDates().get(area.getDates().size() - 1);
                if (latest != null && latest.getStart() != null && !latest.getStart().isAfter(now) && latest.getEnd() == null) return true;
            }
        }
        return false;
    }

    private static boolean containsNow(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        return start != null && !start.isAfter(now) && (end == null || !end.isBefore(now));
    }
}
