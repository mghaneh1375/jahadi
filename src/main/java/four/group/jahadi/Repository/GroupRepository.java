package four.group.jahadi.Repository;

import four.group.jahadi.Models.Group;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GroupRepository extends MongoRepository<Group, ObjectId>, FilterableRepository<Group> {

    @Query(value = "{isActive: true, removeAt: null}", count = true)
    Integer totalCount();

    @Query(value = "{name:{$regex:?0,$options:'i'}, removeAt: null}", sort = "{'name': 1}")
    Page<Group> findLikeName(String name, Pageable pageable);

    @Query(value = "{name: ?0, removeAt: null}")
    Optional<Group> findByName(String name);

    @Query(value = "{_id: {$in : ?0}, removeAt: null}", count = true)
    Integer countBy_idIn(List<ObjectId> ids);

    @Query(value = "{code: ?0}", count = true)
    Integer countByCode(Integer code);

    @Query(value = "{code: ?0, removeAt: null}", fields = "{_id: 1, name:  1}")
    Optional<Group> findByCode(Integer code);

    @Query(value = "{_id: {$in : ?0}}", fields = "{ 'name': 1, 'deletedName': 1, 'removeAt': 1, 'color': 1, 'isActive': 1, 'owner': 1, 'pic': 1 }")
    List<Group> findByIdsIn(List<ObjectId> ids);

    @Query(value = "{_id: {$in : ?0}}")
    List<Group> findFullInfoByIds(List<ObjectId> ids);

    @Query(value = "{owner: ?0, removeAt: null}")
    Optional<Group> findByOwner(ObjectId userId);

    @Query(value = "{_id: ?0, removeAt: null}")
    Optional<Group> findUndeletedById(ObjectId id);

    @Query(value = "{owner: ?0, _id: {$ne: ?1}, removeAt: null}", exists = true)
    boolean existsUndeletedByOwnerAndIdNot(ObjectId owner, ObjectId excludedGroup);

    @Query(value = "{ '_id': { $in: ?0 } }",
            fields = "{ 'name': 1, 'deletedName': 1, 'removeAt': 1, 'pic': 1 }")
    List<Group> findDigestByIdsIn(List<ObjectId> ids);

    @Query(value = "{removeAt: null}", fields = "{name: 1}", sort = "{name: 1, _id: 1}")
    List<Group> findAllDashboardFilterOptions();
}
