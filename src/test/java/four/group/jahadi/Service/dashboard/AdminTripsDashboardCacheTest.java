package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.dashboard.PerProvinceData;
import four.group.jahadi.DTO.groupDashboard.PerProvinceDto;
import four.group.jahadi.DTO.groupDashboard.TripsPerMonthDto;
import four.group.jahadi.Repository.AdminTripsReportRepository;
import four.group.jahadi.Repository.Area.impl.GroupStatistics;
import four.group.jahadi.Repository.Area.impl.MonthlyTripCount;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminTripsDashboardCacheTest {
    @Test
    void refreshReplacesGlobalTotals() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminTripsReportRepository repository = context.getBean(AdminTripsReportRepository.class);
            AdminTripsDashboardService service = context.getBean(AdminTripsDashboardService.class);
            GroupStatistics first = new GroupStatistics();
            GroupStatistics fresh = new GroupStatistics();
            when(repository.allTrips()).thenReturn(first, fresh);
            assertSame(first, service.allTrips());
            assertSame(first, service.allTrips());
            assertNotNull(first.getRefreshAt());
            verify(repository).allTrips();
            assertSame(fresh, service.allTripsForceReload());
            assertSame(fresh, service.allTrips());
            verify(repository, times(2)).allTrips();
        }
    }

    @Test
    void chartsCacheSeparateYearsAndDateRangesAndRefreshOnlyTheSelectedFilter() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminTripsReportRepository repository = context.getBean(AdminTripsReportRepository.class);
            AdminTripsDashboardService service = context.getBean(AdminTripsDashboardService.class);
            when(repository.tripsPerMonth("1405")).thenReturn(List.of(new MonthlyTripCount(1, 2L)), List.of(new MonthlyTripCount(1, 3L)));
            when(repository.tripsPerMonth("1404")).thenReturn(List.of(new MonthlyTripCount(1, 1L)));
            TripsPerMonthDto firstYear = service.tripsPerMonth("1405");
            TripsPerMonthDto otherYear = service.tripsPerMonth("1404");
            assertSame(firstYear, service.tripsPerMonth("1405"));
            TripsPerMonthDto refreshed = service.tripsPerMonthForceReload("1405");
            assertSame(refreshed, service.tripsPerMonth("1405"));
            assertEquals(3L, refreshed.getData().get(0).getCount());
            assertSame(otherYear, service.tripsPerMonth("1404"));
            verify(repository, times(2)).tripsPerMonth("1405");
            verify(repository).tripsPerMonth("1404");

            when(repository.perProvinceTrips("1405-01-01", "1405-07-26")).thenReturn(List.of(new PerProvinceData("تهران", 2)), List.of(new PerProvinceData("تهران", 3)));
            when(repository.perProvinceTrips("1405-01-01", "1405-07-27")).thenReturn(List.of(new PerProvinceData("تهران", 4)));
            PerProvinceDto firstRange = service.perProvinceTrips("1405-01-01", "1405-07-26");
            PerProvinceDto otherRange = service.perProvinceTrips("1405-01-01", "1405-07-27");
            assertSame(firstRange, service.perProvinceTrips("1405-01-01", "1405-07-26"));
            PerProvinceDto freshRange = service.perProvinceTripsForceReload("1405-01-01", "1405-07-26");
            assertSame(freshRange, service.perProvinceTrips("1405-01-01", "1405-07-26"));
            assertEquals(3, freshRange.getData().get(0).getCount());
            assertSame(otherRange, service.perProvinceTrips("1405-01-01", "1405-07-27"));
            verify(repository, times(2)).perProvinceTrips("1405-01-01", "1405-07-26");
            verify(repository).perProvinceTrips("1405-01-01", "1405-07-27");
        }
    }

    @Configuration
    @EnableCaching
    static class Config {
        @Bean CacheManager cacheManager() { return new ConcurrentMapCacheManager(); }
        @Bean AdminTripsReportRepository repository() { return mock(AdminTripsReportRepository.class); }
        @Bean AdminTripsDashboardService service(AdminTripsReportRepository repository) { return new AdminTripsDashboardService(repository); }
    }
}
