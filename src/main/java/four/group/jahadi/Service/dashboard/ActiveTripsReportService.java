package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.profile.ActiveTripsCartable;
import four.group.jahadi.DTO.profile.AreaStat;
import four.group.jahadi.DTO.profile.ModuleStat;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.Area.impl.AreaPatientCount;
import four.group.jahadi.Repository.Area.impl.PatientStatistics;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static four.group.jahadi.Service.dashboard.JahadgarDashboardService.IN_PROGRESS;

@Service
@RequiredArgsConstructor
public class ActiveTripsReportService {
    private final TripRepository tripRepository;
    private final PatientsInAreaRepository patientsRepository;
    private final UserRepository userRepository;

    public ActiveTripsCartable forGroup(ObjectId groupId) {
        Objects.requireNonNull(groupId, "A group is required for a group report");
        LocalDateTime now = LocalDateTime.now();
        return build(tripRepository.findActiveTripFullByGroupId(groupId, now), now);
    }

    public ActiveTripsCartable allActiveTrips() {
        LocalDateTime now = LocalDateTime.now();
        return build(tripRepository.findActiveTripsFull(now), now);
    }

    private ActiveTripsCartable build(List<Trip> trips, LocalDateTime now) {
        List<AreaStat> areas = new ArrayList<>();
        Set<ObjectId> memberIds = new HashSet<>();
        Set<ObjectId> moduleIds = new HashSet<>();
        for (Trip trip : trips) {
            if (trip.getAreas() == null) continue;
            for (Area area : trip.getAreas()) {
                if (area.getStartAt() == null || area.getEndAt() == null
                        || area.getStartAt().isAfter(now) || area.getEndAt().isBefore(now)) continue;
                List<ObjectId> members = area.getMembers() == null ? List.of() : area.getMembers();
                memberIds.addAll(members);
                List<ModuleStat> modules = area.getModules() == null ? List.of() : area.getModules().stream()
                        .filter(module -> module.getMembers() != null && module.getModuleId() != null)
                        .map(module -> ModuleStat.builder().id(module.getModuleId()).name(module.getModuleName())
                                .patients(0).receptedPatients(0).waitingPatients(0).build())
                        .collect(Collectors.toList());
                modules.forEach(module -> moduleIds.add(module.getId()));
                areas.add(AreaStat.builder().id(area.getId()).name(area.getName()).role("مسئول اردو")
                        .tripId(trip.getId()).tripName(trip.getName()).city(area.getCity())
                        .start(area.getStartAt()).end(area.getEndAt()).isOwner(true).status(IN_PROGRESS)
                        .members(members).maleMembers(0).femaleMembers(0).totalPatients(0).moduleStats(modules).build());
            }
        }
        if (areas.isEmpty()) return new ActiveTripsCartable(areas);

        List<User> members = memberIds.isEmpty() ? List.of() : userRepository.findByIdsIn(new ArrayList<>(memberIds));
        List<ObjectId> areaIds = areas.stream().map(AreaStat::getId).collect(Collectors.toList());
        List<PatientStatistics> statistics = moduleIds.isEmpty() ? List.of()
                : patientsRepository.getPatientStatisticsByAreasAndModules(areaIds, new ArrayList<>(moduleIds));
        List<AreaPatientCount> patientCounts = patientsRepository.getTotalPatientsByAreas(areaIds);
        for (AreaStat area : areas) {
            for (User member : members) {
                if (!area.getMembers().contains(member.getId())) continue;
                if (member.getSex() == Sex.MALE) area.setMaleMembers(area.getMaleMembers() + 1);
                else if (member.getSex() == Sex.FEMALE) area.setFemaleMembers(area.getFemaleMembers() + 1);
            }
            for (ModuleStat module : area.getModuleStats()) {
                statistics.stream().filter(row -> Objects.equals(row.get_id().getAreaId(), area.getId())
                                && Objects.equals(row.get_id().getModuleId(), module.getId())).findFirst().ifPresent(row -> {
                            int total = row.getTotal() == null ? 0 : row.getTotal();
                            int accepted = row.getAccepted() == null ? 0 : row.getAccepted();
                            module.setPatients(total);
                            module.setReceptedPatients(accepted);
                            module.setWaitingPatients(total - accepted);
                        });
            }
            patientCounts.stream().filter(row -> Objects.equals(row.get_id(), area.getId())).findFirst()
                    .ifPresent(row -> area.setTotalPatients(row.getTotalPatients()));
        }
        return new ActiveTripsCartable(areas);
    }
}
