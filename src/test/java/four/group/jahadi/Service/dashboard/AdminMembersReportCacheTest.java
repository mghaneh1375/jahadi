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
import org.bson.types.ObjectId;

class AdminMembersReportCacheTest {
    @Test
    void refreshReplacesTheCachedGlobalReport() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminMembersReportRepository repository = context.getBean(AdminMembersReportRepository.class);
            AdminDashboardService service = context.getBean(AdminDashboardService.class);
            GroupMembersReport first = new GroupMembersReport();
            GroupMembersReport fresh = new GroupMembersReport();
            when(repository.membersReport(any(), isNull())).thenReturn(first, fresh);
            assertSame(first, service.membersReport(null));
            assertSame(first, service.membersReport(null));
            verify(repository, times(1)).membersReport(any(), isNull());
            assertSame(fresh, service.membersReportForceReload(null));
            assertSame(fresh, service.membersReport(null));
            verify(repository, times(2)).membersReport(any(), isNull());
        }
    }

    @Test
    void selectedGroupsUseSeparateMemberCaches() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminMembersReportRepository repository = context.getBean(AdminMembersReportRepository.class);
            AdminDashboardService service = context.getBean(AdminDashboardService.class);
            ObjectId firstGroup = new ObjectId();
            ObjectId secondGroup = new ObjectId();
            GroupMembersReport first = new GroupMembersReport();
            GroupMembersReport second = new GroupMembersReport();
            when(repository.membersReport(any(), eq(firstGroup))).thenReturn(first);
            when(repository.membersReport(any(), eq(secondGroup))).thenReturn(second);
            assertSame(first, service.membersReport(firstGroup));
            assertSame(second, service.membersReport(secondGroup));
            assertSame(first, service.membersReport(firstGroup));
            verify(repository).membersReport(any(), eq(firstGroup));
            verify(repository).membersReport(any(), eq(secondGroup));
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
