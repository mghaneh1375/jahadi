package four.group.jahadi.Service.dashboard;

import four.group.jahadi.Models.ReportThreshold;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Service.admin.ThresholdService;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminProvinceMetricsRefreshTest {
    @Test
    void allSixMetricRefreshesReplaceCachedReportsWithoutMixingMetricsOrDateRanges() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            ThresholdService thresholds = mock(ThresholdService.class);
            when(thresholds.getThreshold(any())).thenReturn(ReportThreshold.builder().criticalValue(3).midValue(5).build());
            context.getBeanFactory().registerSingleton("thresholds", thresholds);
            context.register(Config.class);
            context.refresh();
            AdminDashboardService service = context.getBean(AdminDashboardService.class);
            String from = "1405-01-01";
            String to = "1405-07-27";
            List<Supplier<?>> normal = List.of(
                    () -> service.areasPerProvince(from, to), () -> service.membersPerProvince(from, to),
                    () -> service.patientsPerProvince(from, to), () -> service.drugsPerProvince(from, to),
                    () -> service.externalServicesPerProvince(from, to), () -> service.finantialExternalServicesPerProvince(from, to));
            List<Supplier<?>> refresh = List.of(
                    () -> service.areasPerProvinceForceReload(from, to), () -> service.membersPerProvinceForceReload(from, to),
                    () -> service.patientsPerProvinceForceReload(from, to), () -> service.drugsPerProvinceForceReload(from, to),
                    () -> service.externalServicesPerProvinceForceReload(from, to), () -> service.finantialExternalServicesPerProvinceForceReload(from, to));
            for (int metric = 0; metric < normal.size(); metric++) {
                Object first = normal.get(metric).get();
                assertSame(first, normal.get(metric).get());
                Object fresh = refresh.get(metric).get();
                assertNotSame(first, fresh);
                assertSame(fresh, normal.get(metric).get());
            }
            TripRepository trips = context.getBean(TripRepository.class);
            verify(trips, times(2)).countTripsByStateInDateRange(any(), any());
            verify(trips, times(2)).countMembersByStateInDateRange(any(), any());
            verify(context.getBean(PatientsInAreaRepository.class), times(2)).countPatientsByStateInDateRange(any(), any());
            verify(context.getBean(DrugsInAreaRepository.class), times(2)).countDrugsByStateInDateRange(any(), any());
            ExternalReferralRepository services = context.getBean(ExternalReferralRepository.class);
            verify(services, times(2)).countExternalServicesByStateInDateRange(any(), any());
            verify(services, times(2)).amountSumExternalServicesByStateInDateRange(any(), any());
            Object changedRange = service.areasPerProvince(from, "1405-07-28");
            assertNotSame(changedRange, normal.get(0).get());
            verify(trips, times(3)).countTripsByStateInDateRange(any(), any());
        }
    }

    @Configuration
    @EnableCaching
    static class Config {
        @Bean CacheManager cacheManager() { return new ConcurrentMapCacheManager(); }
        @Bean TripRepository trips() { return mock(TripRepository.class); }
        @Bean PatientsInAreaRepository patients() { return mock(PatientsInAreaRepository.class); }
        @Bean DrugsInAreaRepository drugs() { return mock(DrugsInAreaRepository.class); }
        @Bean ExternalReferralRepository services() { return mock(ExternalReferralRepository.class); }
        @Bean AdminDashboardService service(TripRepository trips, PatientsInAreaRepository patients, DrugsInAreaRepository drugs,
                                           ExternalReferralRepository services, ThresholdService thresholds) {
            return new AdminDashboardService(null, null, trips, null, drugs, patients, services, null, thresholds, null);
        }
    }
}
