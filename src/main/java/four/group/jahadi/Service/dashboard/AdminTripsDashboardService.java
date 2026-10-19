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

@Service
@RequiredArgsConstructor
public class AdminTripsDashboardService {
    private final AdminTripsReportRepository repository;

    public List<ProvinceGroupTrips> provinceGroupTrips(String province, String from, String to) {
        return repository.provinceGroupTrips(province, from, to);
    }

    @Cacheable(value = "admin-all-trips", key = "'all'")
    public GroupStatistics allTrips() {
        GroupStatistics result = repository.allTrips();
        result.setRefreshAt(LocalDateTime.now());
        return result;
    }

    @CachePut(value = "admin-all-trips", key = "'all'")
    public GroupStatistics allTripsForceReload() {
        return allTrips();
    }

    @Cacheable(value = "admin-trips-per-month", key = "#year")
    public TripsPerMonthDto tripsPerMonth(String year) {
        return TripsPerMonthDto.builder().data(repository.tripsPerMonth(year)).refreshAt(LocalDateTime.now()).build();
    }

    @CachePut(value = "admin-trips-per-month", key = "#year")
    public TripsPerMonthDto tripsPerMonthForceReload(String year) {
        return tripsPerMonth(year);
    }

    @Cacheable(value = "admin-per-province-trips", key = "#from + '_' + #to")
    public PerProvinceDto perProvinceTrips(String from, String to) {
        return PerProvinceDto.builder().data(repository.perProvinceTrips(from, to)).refreshAt(LocalDateTime.now()).build();
    }

    @CachePut(value = "admin-per-province-trips", key = "#from + '_' + #to")
    public PerProvinceDto perProvinceTripsForceReload(String from, String to) {
        return perProvinceTrips(from, to);
    }
}
