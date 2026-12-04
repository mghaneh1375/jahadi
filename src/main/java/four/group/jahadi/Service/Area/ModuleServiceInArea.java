package four.group.jahadi.Service.Area;


import four.group.jahadi.DTO.Area.CompleteAreaDto;
import four.group.jahadi.DTO.Area.UserAccess;
import four.group.jahadi.Enums.AccessInModuleArea;
import four.group.jahadi.Enums.Access;
import four.group.jahadi.Service.GroupReportService;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.Area.PatientForm;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Utility.Utility;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static four.group.jahadi.Service.Area.AreaUtils.findArea;
import static four.group.jahadi.Tests.Modules.ModuleSeeder.tabIcons;
import static four.group.jahadi.Utility.Utility.getLastLocalDateTime;
import static four.group.jahadi.Utility.Utility.getLocalDateTime;

@Service
public class ModuleServiceInArea {

    @Autowired
    private TripRepository tripRepository;
    @Autowired
    private ModuleRepository moduleRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PatientsInAreaRepository patientsInAreaRepository;

    @Autowired
    private CountryRepository countryRepository;

    @Autowired
    private StateRepository stateRepository;

    @Autowired
    private CityRepository cityRepository;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private GroupReportService groupReportService;

    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true)
    })
    public void setModules(ObjectId userId, ObjectId areaId, List<ObjectId> moduleIds) {

        Trip wantedTrip = tripRepository.findByAreaIdAndOwnerId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        List<Module> foundModules = moduleRepository.findByIds(moduleIds);
//        if (foundModules.size() != moduleIds.size())
//            throw new NotAccessException();

        Area foundArea = wantedTrip
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        List<ModuleInArea> modules = foundArea.getModules();
        List<ModuleInArea> newList = new ArrayList<>();
        moduleIds.forEach(objectId -> {
            Optional<ModuleInArea> moduleInAreaOptional =
                    modules.stream().filter(moduleInArea -> moduleInArea.getModuleId().equals(objectId)).findFirst();
            if (moduleInAreaOptional.isEmpty()) {
                foundModules
                        .stream()
                        .filter(module -> module.getId().equals(objectId))
                        .findFirst()
                        .ifPresent(foundModule -> newList.add(ModuleInArea.builder()
                                .id(new ObjectId())
                                .moduleId(objectId)
                                .moduleName(foundModule.getName())
                                .moduleTabName(foundModule.getTabName())
                                .build()
                        ));
            } else
                newList.add(moduleInAreaOptional.get());
        });

        foundArea.setModules(newList);
        tripRepository.save(wantedTrip);
    }

    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true)
    })
    public void removeModule(ObjectId userId, ObjectId areaId, List<ObjectId> moduleIds) {

        Trip wantedTrip = tripRepository.findByAreaIdAndOwnerId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        Area foundArea = wantedTrip
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        List<ModuleInArea> moduleInAreas = foundArea.getModules();
        int count = moduleInAreas.size();

        moduleInAreas.removeIf(moduleInArea -> moduleIds.contains(moduleInArea.getId()));
        if (moduleInAreas.size() != count) {
            foundArea.setModules(moduleInAreas);
            tripRepository.save(wantedTrip);
        }
    }

    public ResponseEntity<List<ModuleInArea>> getModulesInTab(ObjectId userId, ObjectId areaId, String tabName) {
        List<ModuleInArea> cached = cacheService.getCachedModules(userId, areaId, tabName);
        if (cached != null) {
            return new ResponseEntity<>(cached, HttpStatus.OK);
        }

        Area foundArea = tripRepository.findByAreaIdAndResponsibleId(areaId, userId)
                .orElseThrow(InvalidIdException::new)
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        boolean isOwner = foundArea.getOwnerId().equals(userId);
        List<ModuleInArea> modules = foundArea.getModules();

        List<Module> areaModules = moduleRepository.findTabNamesByIds(
                foundArea.getModules().stream().map(ModuleInArea::getModuleId).collect(Collectors.toList())
        );

        if (areaModules.size() == 0)
            return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);

        List<ModuleInArea> output = new ArrayList<>();

        modules.forEach(moduleInArea -> {
            if (areaModules.stream()
                    .noneMatch(module -> module.getId().equals(moduleInArea.getModuleId()) && module.getTabName().equals(tabName)))
                return;

            List<ObjectId> members = moduleInArea.getMembers();
            List<ObjectId> secretaries = moduleInArea.getSecretaries();

            moduleInArea.setAccesses(isOwner ? Collections.singletonList(AccessInModuleArea.FULL) :
                    !members.contains(userId) && !secretaries.contains(userId) ? Collections.singletonList(AccessInModuleArea.NONE) :
                            members.contains(userId) && secretaries.contains(userId) ?
                                    List.of(AccessInModuleArea.RESPONSIBLE, AccessInModuleArea.SECRETARY) :
                                    members.contains(userId) ? Collections.singletonList(AccessInModuleArea.RESPONSIBLE) :
                                            Collections.singletonList(AccessInModuleArea.SECRETARY)
            );

            moduleInArea.setKind(areaModules.stream().filter(m -> m.getId().equals(moduleInArea.getModuleId()))
                    .findFirst().map(Module::getKind).orElse("DYNAMIC"));
            output.add(moduleInArea);
        });

        cacheService.cacheModulesResult(userId, areaId, tabName, output);
        return new ResponseEntity<>(output, HttpStatus.OK);
    }

    public ResponseEntity<List<ModuleInArea>> modulesForCaller(TokenInfo caller, ObjectId areaId) {
        if (caller.getAccesses().contains(Access.GROUP)) {
            ObjectId groupId = groupReportService.requireGroupReportAccess(caller);
            Area groupArea = findArea(tripRepository.findByGroupIdAndAreaId(groupId, areaId)
                    .orElseThrow(NotAccessException::new), areaId);
            return modulesForResponsible(groupId, groupArea);
        }

        Optional<Trip> responsibleTrip = tripRepository.findByAreaIdAndResponsibleId(areaId, caller.getUserId());
        if (responsibleTrip.isPresent())
            return modulesForResponsible(caller.getUserId(), findArea(responsibleTrip.get(), areaId));

        Area area;
        if (caller.getAccesses().contains(Access.ADMIN)) {
            area = findArea(tripRepository.findByAreaId(areaId).orElseThrow(InvalidIdException::new), areaId);
        } else {
            ObjectId groupId = groupReportService.requireGroupReportAccess(caller);
            area = findArea(tripRepository.findByGroupIdAndAreaId(groupId, areaId)
                    .orElseThrow(NotAccessException::new), areaId);
        }

        // Reporting readers receive module metadata without staff identities or clinical permissions.
        return ResponseEntity.ok(area.getModules().stream().map(module -> ModuleInArea.builder()
                .id(module.getId())
                .moduleId(module.getModuleId())
                .moduleName(module.getModuleName())
                .moduleTabName(module.getModuleTabName())
                .accesses(Collections.singletonList(AccessInModuleArea.NONE))
                .build()).collect(Collectors.toList()));
    }

    private ResponseEntity<List<ModuleInArea>> modulesForResponsible(ObjectId userId, Area foundArea) {
        boolean isOwner = foundArea.getOwnerId().equals(userId);

        List<ModuleInArea> modules = foundArea.getModules();
        Set<ObjectId> userIds = new HashSet<>();

        for (ModuleInArea module : modules) {
            userIds.addAll(module.getMembers());
            userIds.addAll(module.getSecretaries());
        }

        List<User> users = userRepository.findByIdsIn(new ArrayList<>(userIds));
        modules.forEach(moduleInArea -> {

            List<ObjectId> members = moduleInArea.getMembers();
            List<ObjectId> secretaries = moduleInArea.getSecretaries();
            List<User> usersInModule = new ArrayList<>();
            List<User> secretariesInModule = new ArrayList<>();

            members.forEach(objectId -> usersInModule.add(users.stream().filter(user -> user.getId().equals(objectId)).findFirst()
                    .get()));

            secretaries.forEach(objectId -> secretariesInModule.add(
                            users.stream().filter(user -> user.getId().equals(objectId)).findFirst()
                                    .get()
                    )
            );

            moduleInArea.setUsers(usersInModule);
            moduleInArea.setSecretaryUsers(secretariesInModule);

            moduleInArea.setAccesses(isOwner ? Collections.singletonList(AccessInModuleArea.FULL) :
                    !members.contains(userId) && !secretaries.contains(userId) ? Collections.singletonList(AccessInModuleArea.NONE) :
                            members.contains(userId) && secretaries.contains(userId) ?
                                    List.of(AccessInModuleArea.RESPONSIBLE, AccessInModuleArea.SECRETARY) :
                                    members.contains(userId) ? Collections.singletonList(AccessInModuleArea.RESPONSIBLE) :
                                            Collections.singletonList(AccessInModuleArea.SECRETARY)
            );
        });

        return new ResponseEntity<>(modules, HttpStatus.OK);
    }

    public ResponseEntity<List<ModuleInArea>> modulesForJahadgar(ObjectId userId, ObjectId areaId, String tabName) {

        Area foundArea = tripRepository.findByAreaIdAndResponsibleId(areaId, userId)
                .orElseThrow(InvalidIdException::new)
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        List<ModuleInArea> modules = tabName == null
                ? foundArea.getModules()
                : foundArea.getModules().stream().filter(module -> Objects.equals(module.getModuleTabName(), tabName)).collect(Collectors.toList());
        modules.forEach(moduleInArea -> {
            moduleInArea.setHasSecretaryAccess(moduleInArea.getSecretaries().contains(userId));
            moduleInArea.setHasDoctorAccess(moduleInArea.getMembers().contains(userId));
        });

        return new ResponseEntity<>(modules, HttpStatus.OK);
    }

    @Cacheable(cacheNames = "tabs", key = "#userId + '_' + #areaId + '_' + #groupId")
    public ResponseEntity<Map<String, String>> tabs(ObjectId userId, ObjectId areaId, ObjectId groupId) {
        Trip trip;
        if (groupId != null)
            trip = tripRepository.findByGroupIdAndAreaId(groupId, areaId)
                    .orElseThrow(InvalidIdException::new);
        else
            trip = tripRepository.findByAreaIdAndResponsibleId(areaId, userId)
                    .orElseThrow(InvalidIdException::new);

        Area foundArea = trip
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        HashMap<String, String> tabs = new HashMap<>();
        foundArea.getModules()
                .stream()
                .map(ModuleInArea::getModuleTabName)
                .distinct().forEach(s -> tabs.put(s, "دندانپزشکی".equals(s) ? "icon-doctor-1" : tabIcons.getOrDefault(s, "")));

        return ResponseEntity.ok(tabs);
    }

    public ResponseEntity<Module> getModule(ObjectId userId, ObjectId areaId, ObjectId moduleId) {
        Trip trip = tripRepository.findByAreaIdAndResponsibleIdAndModuleId(
                areaId, userId, moduleId
        ).orElseThrow(NotAccessException::new);

        Area area = AreaUtils.findStartedArea(trip, areaId, false);
        AreaUtils.findModule(
                area, moduleId, null, null
// todo: check
//                userId.equals(area.getOwnerId()) ? null : userId,
//                userId.equals(area.getOwnerId()) ? null : userId
        );

        Module module = moduleRepository.findById(moduleId).orElseThrow(UnknownError::new);
        module.getSubModules().forEach(subModule -> subModule.setQuestions(null));

        return new ResponseEntity<>(module, HttpStatus.OK);
    }

    @Cacheable(cacheNames = "subModule", key = "#moduleId + '_' + #subModuleId")
    public ResponseEntity<SubModule> getSubModule(
            ObjectId userId, ObjectId areaId,
            ObjectId moduleId, ObjectId subModuleId,
            ObjectId patientId
    ) {
//        Trip trip = tripRepository.findByAreaIdAndResponsibleIdAndModuleId(
//                areaId, userId, moduleId
//        ).orElseThrow(NotAccessException::new);
//
//        Area area = AreaUtils.findStartedArea(trip, areaId);
//        AreaUtils.findModule(
//                area, moduleId,
//                null, null
////              todo:
////                userId.equals(area.getOwnerId()) ? null : userId,
////                userId.equals(area.getOwnerId()) ? null : userId
//        );

        Module module = moduleRepository.findById(moduleId).orElseThrow(UnknownError::new);
        SubModule wantedSubModule = module.getSubModules()
                .stream()
                .filter(subModule -> Objects.equals(subModule.getId(), subModuleId))
                .findFirst()
                .orElseThrow(InvalidIdException::new);

        if (patientId != null) {
            AtomicBoolean hasForm = new AtomicBoolean(false);
            patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                    .ifPresent(patientInArea -> {
                        if (patientInArea.getReferrals() == null) return;
                        if (patientInArea.getReferrals().stream().filter(patientReferral -> patientReferral.getModuleId().equals(moduleId))
                                .map(patientReferral -> patientReferral.getForms().stream().map(PatientForm::getSubModuleId).collect(Collectors.toList()))
                                .collect(Collectors.toList())
                                .stream()
                                .flatMap(List::stream)
                                .collect(Collectors.toList()).contains(subModuleId))
                            hasForm.set(true);
                    });
            wantedSubModule.setHasPatientForm(hasForm.get());
        }
        return new ResponseEntity<>(wantedSubModule, HttpStatus.OK);
    }

    static Object[] checkUsers(ObjectId userId, ObjectId areaId,
                               List<ObjectId> userIds, TripRepository tripRepository
    ) {

        Trip wantedTrip = tripRepository.findByAreaIdAndOwnerId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        Area area = findArea(wantedTrip, areaId, userId);

        List<ObjectId> membersInArea = area.getMembers();
        AtomicBoolean hasIllegalUser = new AtomicBoolean(false);

        userIds.forEach(objectId -> {
            if (!membersInArea.contains(objectId)) {
                hasIllegalUser.set(true);
            }
        });

        if (hasIllegalUser.get())
            throw new InvalidFieldsException("مقادیر ورودی معتبر نمی باشد");

        return new Object[]{wantedTrip, area};
    }

    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true),
            @CacheEvict(value = "regionMembers", allEntries = true)
    })
    public synchronized void setMembersToModule(
            ObjectId userId, ObjectId areaId,
            ObjectId moduleIdInArea, List<ObjectId> userIds
    ) {
        Object[] tmp = checkUsers(userId, areaId, userIds, tripRepository);
        Trip wantedTrip = (Trip) tmp[0];
        Area foundArea = (Area) tmp[1];

        ModuleInArea foundModuleInArea = foundArea.getModules().stream()
                .filter(moduleInArea -> moduleInArea.getId().equals(moduleIdInArea)).findFirst()
                .orElseThrow(InvalidIdException::new);

        foundModuleInArea.setMembers(userIds);
        tripRepository.save(wantedTrip);
    }

    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true),
            @CacheEvict(value = "regionMembers", allEntries = true)
    })
    public void removeMemberFromModule(ObjectId userId, ObjectId areaId,
                                       ObjectId moduleIdInArea, ObjectId wantedUserId) {

        Trip wantedTrip = tripRepository.findByAreaIdAndOwnerId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        Area foundArea = wantedTrip
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        ModuleInArea foundModuleInArea = foundArea.getModules().stream()
                .filter(moduleInArea -> moduleInArea.getId().equals(moduleIdInArea)).findFirst()
                .orElseThrow(InvalidIdException::new);

        List<ObjectId> members = foundModuleInArea.getMembers();
        if (!members.contains(wantedUserId))
            throw new InvalidIdException();

        members.remove(wantedUserId);
        tripRepository.save(wantedTrip);
    }


    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true),
            @CacheEvict(value = "regionMembers", allEntries = true)
    })
    public synchronized void addSecretariesToModule(ObjectId userId, ObjectId areaId,
                                                    ObjectId moduleIdInArea, List<ObjectId> userIds) {

        Object[] tmp = checkUsers(userId, areaId, userIds, tripRepository);
        Trip wantedTrip = (Trip) tmp[0];
        Area foundArea = (Area) tmp[1];

        ModuleInArea foundModuleInArea = foundArea.getModules().stream()
                .filter(moduleInArea -> moduleInArea.getId().equals(moduleIdInArea)).findFirst()
                .orElseThrow(InvalidIdException::new);

        List<ObjectId> secretaries = foundModuleInArea.getSecretaries();
        for (ObjectId oId : userIds) {
            if (secretaries.contains(oId)) continue;
            secretaries.add(oId);
        }

        foundModuleInArea.setSecretaries(secretaries);
        tripRepository.save(wantedTrip);
    }

    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true),
            @CacheEvict(value = "regionMembers", allEntries = true)
    })
    public void removeMemberFromSecretaries(ObjectId userId, ObjectId areaId,
                                            ObjectId moduleIdInArea, ObjectId wantedUserId) {

        Trip wantedTrip = tripRepository.findByAreaIdAndOwnerId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        Area foundArea = wantedTrip
                .getAreas().stream().filter(area -> area.getId().equals(areaId))
                .findFirst().orElseThrow(RuntimeException::new);

        ModuleInArea foundModuleInArea = foundArea.getModules().stream()
                .filter(moduleInArea -> moduleInArea.getId().equals(moduleIdInArea)).findFirst()
                .orElseThrow(InvalidIdException::new);

        List<ObjectId> secretaries = foundModuleInArea.getSecretaries();
        if (!secretaries.contains(wantedUserId))
            throw new InvalidIdException();

        secretaries.remove(wantedUserId);
        tripRepository.save(wantedTrip);
    }


    @Caching(evict = {
            @CacheEvict(value = "modules", allEntries = true),
            @CacheEvict(value = "tabs", allEntries = true),
            @CacheEvict(value = "regionMembers", allEntries = true)
    })
    public synchronized void completeAreaInfo(
            ObjectId userId, ObjectId areaId,
            CompleteAreaDto completeAreaDto
    ) {
        City city = cityRepository.findById(completeAreaDto.getCityId()).orElseThrow(() -> {
            throw new InvalidFieldsException("آی دی شهر وارد شده نامعتبر است");
        });

        List<UserAccess> userAccesses = completeAreaDto.getUserAccesses();
        List<ObjectId> members = userAccesses.stream().map(UserAccess::getUserId)
                .distinct().collect(Collectors.toList());

        Trip wantedTrip = tripRepository.findByAreaIdAndOwnerId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        Area foundArea = findArea(wantedTrip, areaId, userId);

        LocalDateTime start = getLocalDateTime(new Date((long) completeAreaDto.getStartAt()));
        LocalDateTime end = getLastLocalDateTime(new Date((long) completeAreaDto.getEndAt()));

        if (wantedTrip.getStartAt().isAfter(start))
            throw new InvalidFieldsException("زمان آغاز باید بعد از " + Utility.convertUTCDateToJalali(wantedTrip.getStartAt()) + " باشد");

        if (wantedTrip.getEndAt().isBefore(end))
            throw new InvalidFieldsException("زمان پایان باید قبل از " + Utility.convertUTCDateToJalali(wantedTrip.getEndAt()) + " باشد");

        State state = stateRepository.findById(city.getStateId()).orElseThrow(RuntimeException::new);
        Country country = countryRepository.findById(state.getCountryId()).orElseThrow(RuntimeException::new);

        foundArea.setCity(city.getName());
        foundArea.setState(state.getName());
        foundArea.setCityId(city.getId());
        foundArea.setStateId(state.getId());
        foundArea.setCountry(country.getName());
        foundArea.setDailyStartAt(completeAreaDto.getDailyStartAt());
        foundArea.setDailyEndAt(completeAreaDto.getDailyEndAt());
        foundArea.setStartAt(start);
        foundArea.setEndAt(end);
        foundArea.setLat(completeAreaDto.getLat());
        foundArea.setLng(completeAreaDto.getLng());
        foundArea.setSerialPrefix(completeAreaDto.getSerialPrefix());
        foundArea.setCoOrg(completeAreaDto.getCoOrg());

        foundArea.setMembers(members);
        List<Module> modules = moduleRepository.findAll();

        foundArea.setModules(
                userAccesses.stream()
                        .map(UserAccess::getAccesses)
                        .flatMap(List::stream)
                        .filter(o -> ObjectId.isValid(o.toString()))
                        .distinct()
                        .map(o -> new ObjectId(o.toString()))
                        .map(o -> {
                            Module foundModule = modules
                                    .stream()
                                    .filter(module -> module.getId().equals(o))
                                    .findFirst().get();

                            return ModuleInArea
                                    .builder()
                                    .id(new ObjectId())
                                    .moduleId(foundModule.getId())
                                    .moduleName(foundModule.getName())
                                    .moduleTabName(foundModule.getTabName())
                                    .members(
                                            userAccesses
                                                    .stream()
                                                    .filter(userAccess -> userAccess.getAccesses().contains(foundModule.getId().toString()))
                                                    .map(UserAccess::getUserId)
                                                    .collect(Collectors.toList())
                                    )
                                    .build();
                        })
                        .collect(Collectors.toList())
        );

        foundArea.setInsurancers(
                userAccesses
                        .stream()
                        .filter(userAccess -> userAccess.getAccesses().contains("insurance"))
                        .map(UserAccess::getUserId)
                        .collect(Collectors.toList())
        );

        foundArea.setTrainers(
                userAccesses
                        .stream()
                        .filter(userAccess -> userAccess.getAccesses().contains("trainer"))
                        .map(UserAccess::getUserId)
                        .collect(Collectors.toList())
        );

        foundArea.setPharmacyManagers(
                userAccesses
                        .stream()
                        .filter(userAccess -> userAccess.getAccesses().contains("pharmacyManager"))
                        .map(UserAccess::getUserId)
                        .collect(Collectors.toList())
        );

        foundArea.setLaboratoryManager(
                userAccesses
                        .stream()
                        .filter(userAccess -> userAccess.getAccesses().contains("laboratoryManager"))
                        .map(UserAccess::getUserId)
                        .collect(Collectors.toList())
        );

        foundArea.setDispatchers(
                userAccesses
                        .stream()
                        .filter(userAccess -> userAccess.getAccesses().contains("dispatcher"))
                        .map(UserAccess::getUserId)
                        .collect(Collectors.toList())
        );

        foundArea.setEquipmentManagers(
                userAccesses
                        .stream()
                        .filter(userAccess -> userAccess.getAccesses().contains("equipmentManager"))
                        .map(UserAccess::getUserId)
                        .collect(Collectors.toList())
        );

        AtomicBoolean isFinished = new AtomicBoolean(true);
        if (foundArea.getCity() == null || foundArea.getLat() == null ||
                foundArea.getLng() == null || foundArea.getStartAt() == null ||
                foundArea.getEndAt() == null || foundArea.getDailyStartAt() == null ||
                foundArea.getDailyEndAt() == null
        )
            isFinished.set(false);

        if (foundArea.getMembers().size() == 0)
            isFinished.set(false);

        if (foundArea.getModules().size() == 0)
            isFinished.set(false);

        if (foundArea.getDispatchers().size() == 0)
            isFinished.set(false);

        foundArea.getModules().forEach(moduleInArea -> {
            if (moduleInArea.getMembers().size() == 0)
                isFinished.set(false);
        });

        foundArea.setFinished(isFinished.get());

        tripRepository.save(wantedTrip);
    }
}
