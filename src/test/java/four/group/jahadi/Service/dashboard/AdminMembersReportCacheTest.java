package four.group.jahadi.Service.dashboard;

import four.group.jahadi.Repository.AdminMembersReportRepository;
import four.group.jahadi.Repository.Area.impl.GroupMembersReport;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminMembersReportCacheTest {
    @Test
    void refreshReplacesTheCachedGlobalReport() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminMembersReportRepository repository = context.getBean(AdminMembersReportRepository.class);
            AdminDashboardService service = context.getBean(AdminDashboardService.class);
            GroupMembersReport first = new GroupMembersReport();
            GroupMembersReport fresh = new GroupMembersReport();
            when(repository.membersReport(any())).thenReturn(first, fresh);
            assertSame(first, service.membersReport());
            assertSame(first, service.membersReport());
            verify(repository, times(1)).membersReport(any());
            assertSame(fresh, service.membersReportForceReload());
            assertSame(fresh, service.membersReport());
            verify(repository, times(2)).membersReport(any());
        }
    }

    @Configuration
    @EnableCaching
    static class Config {
        @Bean CacheManager cacheManager() { return new ConcurrentMapCacheManager(); }
        @Bean AdminMembersReportRepository repository() { return mock(AdminMembersReportRepository.class); }
        @Bean AdminDashboardService service(AdminMembersReportRepository repository) {
            return new AdminDashboardService(null, null, null, null, null, null, null, null, null, repository);
        }
    }
}
