package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.groupDashboard.PerProvinceDto;
import four.group.jahadi.DTO.dashboard.ProvinceGroupTrips;
import four.group.jahadi.DTO.groupDashboard.TripsPerMonthDto;
import four.group.jahadi.Repository.AdminTripsReportRepository;
import four.group.jahadi.Repository.Area.impl.GroupStatistics;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachePut;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import org.bson.types.ObjectId;

@Service
@RequiredArgsConstructor
public class AdminTripsDashboardService {
    private final AdminTripsReportRepository repository;

    public List<ProvinceGroupTrips> provinceGroupTrips(String province, String from, String to, ObjectId groupId) {
        return repository.provinceGroupTrips(province, from, to, groupId);
    }

    @Cacheable(value = "admin-all-trips", key = "#groupId == null ? 'all' : #groupId.toString()")
    public GroupStatistics allTrips(ObjectId groupId) {
        GroupStatistics result = repository.allTrips(groupId);
        result.setRefreshAt(LocalDateTime.now());
        return result;
    }

    @CachePut(value = "admin-all-trips", key = "#groupId == null ? 'all' : #groupId.toString()")
    public GroupStatistics allTripsForceReload(ObjectId groupId) {
        return allTrips(groupId);
    }

    @Cacheable(value = "admin-trips-per-month", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #year")
    public TripsPerMonthDto tripsPerMonth(String year, ObjectId groupId) {
        return TripsPerMonthDto.builder().data(repository.tripsPerMonth(year, groupId)).refreshAt(LocalDateTime.now()).build();
    }

    @CachePut(value = "admin-trips-per-month", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #year")
    public TripsPerMonthDto tripsPerMonthForceReload(String year, ObjectId groupId) {
        return tripsPerMonth(year, groupId);
    }

    @Cacheable(value = "admin-per-province-trips", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #from + '_' + #to")
    public PerProvinceDto perProvinceTrips(String from, String to, ObjectId groupId) {
        return PerProvinceDto.builder().data(repository.perProvinceTrips(from, to, groupId)).refreshAt(LocalDateTime.now()).build();
    }

    @CachePut(value = "admin-per-province-trips", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #from + '_' + #to")
    public PerProvinceDto perProvinceTripsForceReload(String from, String to, ObjectId groupId) {
        return perProvinceTrips(from, to, groupId);
    }
}
