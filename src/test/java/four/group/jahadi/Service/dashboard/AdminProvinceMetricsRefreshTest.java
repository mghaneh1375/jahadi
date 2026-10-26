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
import org.bson.types.ObjectId;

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
                    () -> service.areasPerProvince(from, to, null), () -> service.membersPerProvince(from, to, null),
                    () -> service.patientsPerProvince(from, to, null), () -> service.drugsPerProvince(from, to, null),
                    () -> service.externalServicesPerProvince(from, to, null), () -> service.finantialExternalServicesPerProvince(from, to, null));
            List<Supplier<?>> refresh = List.of(
                    () -> service.areasPerProvinceForceReload(from, to, null), () -> service.membersPerProvinceForceReload(from, to, null),
                    () -> service.patientsPerProvinceForceReload(from, to, null), () -> service.drugsPerProvinceForceReload(from, to, null),
                    () -> service.externalServicesPerProvinceForceReload(from, to, null), () -> service.finantialExternalServicesPerProvinceForceReload(from, to, null));
            for (int metric = 0; metric < normal.size(); metric++) {
                Object first = normal.get(metric).get();
                assertSame(first, normal.get(metric).get());
                Object fresh = refresh.get(metric).get();
                assertNotSame(first, fresh);
                assertSame(fresh, normal.get(metric).get());
            }
            TripRepository trips = context.getBean(TripRepository.class);
            verify(trips, times(2)).countTripsByStateInDateRange(any(java.time.LocalDateTime.class), any(java.time.LocalDateTime.class), isNull());
            verify(trips, times(2)).countMembersByStateInDateRange(any(), any(), isNull());
            verify(context.getBean(PatientsInAreaRepository.class), times(2)).countPatientsByStateInDateRange(any(), any(), isNull());
            verify(context.getBean(DrugsInAreaRepository.class), times(2)).countDrugsByStateInDateRange(any(), any(), isNull());
            ExternalReferralRepository services = context.getBean(ExternalReferralRepository.class);
            verify(services, times(2)).countExternalServicesByStateInDateRange(any(), any(), isNull());
            verify(services, times(2)).amountSumExternalServicesByStateInDateRange(any(), any(), isNull());
            Object changedRange = service.areasPerProvince(from, "1405-07-28", null);
            assertNotSame(changedRange, normal.get(0).get());
            verify(trips, times(3)).countTripsByStateInDateRange(any(java.time.LocalDateTime.class), any(java.time.LocalDateTime.class), isNull());
        }
    }

    @Test
    void selectedGroupMetricsUseGroupAwareQueriesAndCaches() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            ThresholdService thresholds = mock(ThresholdService.class);
            when(thresholds.getThreshold(any())).thenReturn(ReportThreshold.builder().criticalValue(3).midValue(5).build());
            context.getBeanFactory().registerSingleton("thresholds", thresholds);
            context.register(Config.class);
            context.refresh();
            AdminDashboardService service = context.getBean(AdminDashboardService.class);
            ObjectId group = new ObjectId();
            String from = "1405-01-01";
            String to = "1405-07-27";

            service.areasPerProvince(from, to, group);
            service.membersPerProvince(from, to, group);
            service.patientsPerProvince(from, to, group);
            service.drugsPerProvince(from, to, group);
            service.externalServicesPerProvince(from, to, group);
            service.finantialExternalServicesPerProvince(from, to, group);
            service.areasPerProvince(from, to, group);

            verify(context.getBean(TripRepository.class)).countTripsByStateInDateRange(any(), any(), eq(group));
            verify(context.getBean(TripRepository.class)).countMembersByStateInDateRange(any(), any(), eq(group));
            verify(context.getBean(PatientsInAreaRepository.class)).countPatientsByStateInDateRange(any(), any(), eq(group));
            verify(context.getBean(DrugsInAreaRepository.class)).countDrugsByStateInDateRange(any(), any(), eq(group));
            verify(context.getBean(ExternalReferralRepository.class)).countExternalServicesByStateInDateRange(any(), any(), eq(group));
            verify(context.getBean(ExternalReferralRepository.class)).amountSumExternalServicesByStateInDateRange(any(), any(), eq(group));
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
