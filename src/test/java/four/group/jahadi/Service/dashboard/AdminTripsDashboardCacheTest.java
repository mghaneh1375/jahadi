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
import org.bson.types.ObjectId;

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
            when(repository.allTrips(null)).thenReturn(first, fresh);
            assertSame(first, service.allTrips(null));
            assertSame(first, service.allTrips(null));
            assertNotNull(first.getRefreshAt());
            verify(repository).allTrips(null);
            assertSame(fresh, service.allTripsForceReload(null));
            assertSame(fresh, service.allTrips(null));
            verify(repository, times(2)).allTrips(null);
        }
    }

    @Test
    void chartsCacheSeparateYearsAndDateRangesAndRefreshOnlyTheSelectedFilter() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminTripsReportRepository repository = context.getBean(AdminTripsReportRepository.class);
            AdminTripsDashboardService service = context.getBean(AdminTripsDashboardService.class);
            when(repository.tripsPerMonth("1405", null)).thenReturn(List.of(new MonthlyTripCount(1, 2L)), List.of(new MonthlyTripCount(1, 3L)));
            when(repository.tripsPerMonth("1404", null)).thenReturn(List.of(new MonthlyTripCount(1, 1L)));
            TripsPerMonthDto firstYear = service.tripsPerMonth("1405", null);
            TripsPerMonthDto otherYear = service.tripsPerMonth("1404", null);
            assertSame(firstYear, service.tripsPerMonth("1405", null));
            TripsPerMonthDto refreshed = service.tripsPerMonthForceReload("1405", null);
            assertSame(refreshed, service.tripsPerMonth("1405", null));
            assertEquals(3L, refreshed.getData().get(0).getCount());
            assertSame(otherYear, service.tripsPerMonth("1404", null));
            verify(repository, times(2)).tripsPerMonth("1405", null);
            verify(repository).tripsPerMonth("1404", null);

            when(repository.perProvinceTrips("1405-01-01", "1405-07-26", null)).thenReturn(List.of(new PerProvinceData("تهران", 2)), List.of(new PerProvinceData("تهران", 3)));
            when(repository.perProvinceTrips("1405-01-01", "1405-07-27", null)).thenReturn(List.of(new PerProvinceData("تهران", 4)));
            PerProvinceDto firstRange = service.perProvinceTrips("1405-01-01", "1405-07-26", null);
            PerProvinceDto otherRange = service.perProvinceTrips("1405-01-01", "1405-07-27", null);
            assertSame(firstRange, service.perProvinceTrips("1405-01-01", "1405-07-26", null));
            PerProvinceDto freshRange = service.perProvinceTripsForceReload("1405-01-01", "1405-07-26", null);
            assertSame(freshRange, service.perProvinceTrips("1405-01-01", "1405-07-26", null));
            assertEquals(3, freshRange.getData().get(0).getCount());
            assertSame(otherRange, service.perProvinceTrips("1405-01-01", "1405-07-27", null));
            verify(repository, times(2)).perProvinceTrips("1405-01-01", "1405-07-26", null);
            verify(repository).perProvinceTrips("1405-01-01", "1405-07-27", null);
        }
    }

    @Test
    void selectedGroupsUseSeparateTotalCaches() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminTripsReportRepository repository = context.getBean(AdminTripsReportRepository.class);
            AdminTripsDashboardService service = context.getBean(AdminTripsDashboardService.class);
            ObjectId firstGroup = new ObjectId();
            ObjectId secondGroup = new ObjectId();
            GroupStatistics first = new GroupStatistics();
            GroupStatistics second = new GroupStatistics();
            when(repository.allTrips(firstGroup)).thenReturn(first);
            when(repository.allTrips(secondGroup)).thenReturn(second);
            assertSame(first, service.allTrips(firstGroup));
            assertSame(second, service.allTrips(secondGroup));
            assertSame(first, service.allTrips(firstGroup));
            verify(repository).allTrips(firstGroup);
            verify(repository).allTrips(secondGroup);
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
