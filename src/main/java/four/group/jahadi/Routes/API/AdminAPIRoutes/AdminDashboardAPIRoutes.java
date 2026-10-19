package four.group.jahadi.Routes.API.AdminAPIRoutes;


import four.group.jahadi.DTO.dashboard.AdminDashboardData;
import four.group.jahadi.DTO.dashboard.FinantialPerProvinceStatDto;
import four.group.jahadi.DTO.dashboard.PerProvinceStatDto;
import four.group.jahadi.DTO.dashboard.ProvinceGroupTrips;
import four.group.jahadi.DTO.profile.ActiveTripsCartable;
import four.group.jahadi.DTO.groupDashboard.PerProvinceDto;
import four.group.jahadi.DTO.groupDashboard.PatientsAnswersDto;
import four.group.jahadi.DTO.groupDashboard.TripsPerMonthDto;
import four.group.jahadi.DTO.profile.AreaStat;
import four.group.jahadi.Repository.Area.impl.GroupMembersReport;
import four.group.jahadi.Repository.Area.impl.GroupStatistics;
import four.group.jahadi.Repository.Area.impl.PatientStats;
import four.group.jahadi.Service.dashboard.AdminDashboardService;
import four.group.jahadi.Service.dashboard.ActiveTripsReportService;
import four.group.jahadi.Service.dashboard.AdminTripsDashboardService;
import four.group.jahadi.Service.dashboard.AdminPatientsDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.bson.types.ObjectId;

import java.util.List;

@RestController
@RequestMapping(path = "/api/admin/dashboard")
@Validated
@RequiredArgsConstructor
public class AdminDashboardAPIRoutes {

    private final AdminDashboardService adminDashboardService;
    private final AdminTripsDashboardService adminTripsDashboardService;
    private final AdminPatientsDashboardService adminPatientsDashboardService;
    private final ActiveTripsReportService activeTripsReportService;

    @GetMapping(value = "/active-trips")
    public ResponseEntity<ActiveTripsCartable> activeTrips() {
        return ResponseEntity.ok(activeTripsReportService.allActiveTrips());
    }

    @GetMapping(value = "/province-group-trips")
    public ResponseEntity<List<ProvinceGroupTrips>> provinceGroupTrips(
            @RequestParam(value = "province") String province,
            @RequestParam(value = "from") String from,
            @RequestParam(value = "to") String to
    ) {
        return ResponseEntity.ok(adminTripsDashboardService.provinceGroupTrips(province, from, to));
    }

    @GetMapping(value = "/patient-filter-options")
    public ResponseEntity<List<AreaStat>> patientFilterOptions() {
        return ResponseEntity.ok(adminPatientsDashboardService.filterOptions());
    }

    @GetMapping(value = "/get-patients-stat")
    public ResponseEntity<PatientStats> patientStatistics(
            @RequestParam(value = "moduleId", required = false) ObjectId moduleId,
            @RequestParam(value = "areaId", required = false) ObjectId areaId,
            @RequestParam(value = "tripId", required = false) ObjectId tripId,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminPatientsDashboardService.statisticsForceReload(moduleId, areaId, tripId)
                : adminPatientsDashboardService.statistics(moduleId, areaId, tripId));
    }

    @GetMapping(value = "/get-patients-answers")
    public ResponseEntity<PatientsAnswersDto> patientAnswers(
            @RequestParam(value = "moduleId") ObjectId moduleId,
            @RequestParam(value = "areaId", required = false) ObjectId areaId,
            @RequestParam(value = "tripId", required = false) ObjectId tripId,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminPatientsDashboardService.answersForceReload(moduleId, areaId, tripId)
                : adminPatientsDashboardService.answers(moduleId, areaId, tripId));
    }

    @GetMapping(value = "/all-trips")
    public ResponseEntity<GroupStatistics> allTrips(
            @RequestParam(value = "forceRefresh", defaultValue = "false") boolean forceRefresh
    ) {
        return ResponseEntity.ok(forceRefresh
                ? adminTripsDashboardService.allTripsForceReload()
                : adminTripsDashboardService.allTrips());
    }

    @GetMapping(value = "/get-trips-per-month")
    public ResponseEntity<TripsPerMonthDto> tripsPerMonth(
            @RequestParam(value = "year") String year,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminTripsDashboardService.tripsPerMonthForceReload(year)
                : adminTripsDashboardService.tripsPerMonth(year));
    }

    @GetMapping(value = "/per-province-trips")
    public ResponseEntity<PerProvinceDto> perProvinceTrips(
            @RequestParam(value = "from") String from,
            @RequestParam(value = "to") String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminTripsDashboardService.perProvinceTripsForceReload(from, to)
                : adminTripsDashboardService.perProvinceTrips(from, to));
    }

    @GetMapping(value = "/members-report")
    public ResponseEntity<GroupMembersReport> membersReport(
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.membersReportForceReload()
                : adminDashboardService.membersReport());
    }

    @GetMapping(value = "/")
    @ResponseBody
    public ResponseEntity<AdminDashboardData> get() {
        return ResponseEntity.ok(
                adminDashboardService.get()
        );
    }

    @GetMapping(value = "/areasPerProvince")
    @ResponseBody
    public ResponseEntity<PerProvinceStatDto> areasPerProvince(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.areasPerProvinceForceReload(from, to)
                : adminDashboardService.areasPerProvince(from, to));
    }

    @GetMapping(value = "/membersPerProvince")
    @ResponseBody
    public ResponseEntity<PerProvinceStatDto> membersPerProvince(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.membersPerProvinceForceReload(from, to)
                : adminDashboardService.membersPerProvince(from, to));
    }

    @GetMapping(value = "/patientsPerProvince")
    @ResponseBody
    public ResponseEntity<PerProvinceStatDto> patientsPerProvince(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.patientsPerProvinceForceReload(from, to)
                : adminDashboardService.patientsPerProvince(from, to));
    }

    @GetMapping(value = "/drugsPerProvince")
    @ResponseBody
    public ResponseEntity<PerProvinceStatDto> drugsPerProvince(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.drugsPerProvinceForceReload(from, to)
                : adminDashboardService.drugsPerProvince(from, to));
    }

    @GetMapping(value = "/externalServicesPerProvince")
    @ResponseBody
    public ResponseEntity<PerProvinceStatDto> externalServicesPerProvince(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.externalServicesPerProvinceForceReload(from, to)
                : adminDashboardService.externalServicesPerProvince(from, to));
    }

    @GetMapping(value = "/finantialExternalServicesPerProvince")
    @ResponseBody
    public ResponseEntity<FinantialPerProvinceStatDto> finantialExternalServicesPerProvince(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "forceReload", defaultValue = "false") boolean forceReload
    ) {
        return ResponseEntity.ok(forceReload
                ? adminDashboardService.finantialExternalServicesPerProvinceForceReload(from, to)
                : adminDashboardService.finantialExternalServicesPerProvince(from, to));
    }
}
