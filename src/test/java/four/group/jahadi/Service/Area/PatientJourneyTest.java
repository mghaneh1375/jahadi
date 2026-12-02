package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Patient.PatientJourneyRow;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PatientJourneyTest {
    ObjectId user = new ObjectId(), areaId = new ObjectId(), patientId = new ObjectId(), moduleId = new ObjectId(), subId = new ObjectId();
    TripRepository trips = mock(TripRepository.class);
    PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    ModuleRepository modules = mock(ModuleRepository.class);
    UserRepository users = mock(UserRepository.class);
    PatientRepository patients = mock(PatientRepository.class);
    PhpPdfConverter converter = mock(PhpPdfConverter.class);
    PatientJourneyService service = new PatientJourneyService(trips, registrations, modules, users, patients, converter);
    Area area;
    Trip trip;
    PatientsInArea registration;
    @BeforeEach void setup() {
        area = Area.builder().id(areaId).name("منطقه آزمایشی").ownerId(new ObjectId())
                .startAt(LocalDateTime.now().minusDays(1)).endAt(LocalDateTime.now().plusDays(1)).build();
        trip = Trip.builder().name("اردوی آزمایشی").areas(List.of(area)).startAt(area.getStartAt()).endAt(area.getEndAt()).build();
        when(trips.findByAreaId(areaId)).thenReturn(Optional.of(trip));
        registration = PatientsInArea.builder().referrals(new ArrayList<>()).build();
        when(registrations.findByAreaIdAndPatientId(areaId, patientId)).thenReturn(Optional.of(registration));
        when(modules.findAllById(anySet())).thenReturn(Collections.emptyList());
        when(users.findAllById(any())).thenReturn(Collections.emptyList());
    }
    void duty(String role) {
        if (!role.equals("owner")) area.setMembers(List.of(user));
        switch(role) {
            case "owner": area.setOwnerId(user); break;
            case "doctor": area.setModules(List.of(ModuleInArea.builder().members(List.of(user)).build())); break;
            case "secretary": area.setModules(List.of(ModuleInArea.builder().secretaries(List.of(user)).build())); break;
            case "dispatcher": area.setDispatchers(List.of(user)); break;
            case "trainer": area.setTrainers(List.of(user)); break;
            case "insurance": area.setInsurancers(List.of(user)); break;
            case "pharmacy": area.setPharmacyManagers(List.of(user)); break;
            case "equipment": area.setEquipmentManagers(List.of(user)); break;
            case "lab": area.setLaboratoryManager(List.of(user)); break;
        }
    }
    @ParameterizedTest @ValueSource(strings={"owner","doctor","secretary","dispatcher","trainer","insurance","pharmacy","equipment","lab"})
    void currentDutyCanRead(String role) { duty(role); assertTrue(service.journey(user,null,areaId,patientId).isEmpty()); }
    @ParameterizedTest @ValueSource(strings={"doctor","secretary","dispatcher","trainer","insurance","pharmacy","equipment","lab"})
    void pastTripRejectsDutyAndPdfBeforeReadingPatient(String role) {
        duty(role); trip.setEndAt(LocalDateTime.now().minusSeconds(1));
        assertThrows(NotAccessException.class, () -> service.journey(user,null,areaId,patientId));
        assertThrows(NotAccessException.class, () -> service.pdf(user,null,areaId,patientId));
        verifyNoInteractions(registrations, patients, converter);
    }
    @Test void memberWithoutSpecificDutyCanReadDuringActivePeriod() {
        area.setMembers(List.of(user));
        assertTrue(service.journey(user,null,areaId,patientId).isEmpty());
        trip.setEndAt(LocalDateTime.now().minusSeconds(1));
        assertThrows(NotAccessException.class, () -> service.journey(user,null,areaId,patientId));
    }
    @Test void nonMembersAndOtherGroupsAreDenied() {
        area.setMembers(List.of(new ObjectId()));
        assertThrows(NotAccessException.class, () -> service.journey(user,new ObjectId(),areaId,patientId));
        area.setMembers(null);
        assertThrows(NotAccessException.class, () -> service.journey(user,null,areaId,patientId));
    }
    @Test void historicalOwnerAndAuthorizedGroupCanRead() {
        trip.setEndAt(LocalDateTime.now().minusDays(1)); area.setEndAt(trip.getEndAt()); duty("owner");
        assertTrue(service.journey(user,null,areaId,patientId).isEmpty());
        ObjectId group = new ObjectId(); trip.setGroupsWithAccess(List.of(GroupAccess.builder().groupId(group).writeAccess(false).build()));
        assertTrue(service.journey(new ObjectId(),group,areaId,patientId).isEmpty());
    }
    @Test void areaEndAndFutureDatesDenyDuty() {
        duty("trainer"); area.setEndAt(LocalDateTime.now().minusSeconds(1));
        assertThrows(NotAccessException.class, () -> service.journey(user,null,areaId,patientId));
        area.setEndAt(LocalDateTime.now().plusDays(1)); trip.setStartAt(LocalDateTime.now().plusHours(1));
        assertThrows(NotAccessException.class, () -> service.journey(user,null,areaId,patientId));
    }
    @Test void rowsUseEarliestFormAndKeepRepeatedVisitsAndMissingDefinitions() {
        duty("owner");
        PatientForm early = (PatientForm) PatientForm.builder().subModuleId(subId).doctorId(user).build().createId();
        PatientForm late = (PatientForm) PatientForm.builder().subModuleId(subId).doctorId(new ObjectId()).build().createId();
        PatientForm undated = PatientForm.builder().subModuleId(subId).build();
        PatientReferral first = (PatientReferral) PatientReferral.builder().moduleId(moduleId).receptedAt(LocalDateTime.now().minusHours(1))
                .forms(List.of(undated,late,early)).build().createId();
        PatientReferral received = (PatientReferral) PatientReferral.builder().moduleId(moduleId).recepted(true).receptedAt(LocalDateTime.now()).build().createId();
        PatientReferral pending = PatientReferral.builder().moduleId(moduleId).build();
        PatientForm other = (PatientForm) PatientForm.builder().subModuleId(new ObjectId()).build().createId();
        PatientReferral noReception = (PatientReferral) PatientReferral.builder().moduleId(moduleId).forms(List.of(other)).build().createId();
        registration.setReferrals(List.of(first,received,pending,noReception));
        Module module = (Module) Module.builder().name("پزشکی").subModules(List.of(SubModule.builder().id(subId).name("فرم").build())).build().createId();
        module.setId(moduleId);
        when(modules.findAllById(anySet())).thenReturn(List.of(module));
        User doctor = User.builder().name("پزشک آزمایشی").build(); doctor.setId(user);
        when(users.findAllById(any())).thenReturn(List.of(doctor));
        List<PatientJourneyRow> rows = service.journey(user,null,areaId,patientId);
        assertEquals(4,rows.size());
        PatientJourneyRow filled = rows.stream().filter(r -> first.getId().toHexString().equals(r.getReferralId())).findFirst().orElseThrow();
        PatientJourneyRow waiting = rows.stream().filter(r -> r.getReferralId() == null).findFirst().orElseThrow();
        assertFalse(waiting.isRecepted()); assertNull(waiting.getReferAt());
        assertEquals(first.getCreatedAt(), filled.getReferAt());
        assertTrue(rows.stream().filter(r -> received.getId().toHexString().equals(r.getReferralId())).findFirst().orElseThrow().isRecepted());
        assertEquals(early.getCreatedAt(),filled.getFillFormAt());
        assertEquals(user.toHexString(),filled.getDoctorId());
        assertEquals("پزشک آزمایشی",filled.getDoctorName());
        PatientJourneyRow withoutReception = rows.stream().filter(r -> noReception.getId().toHexString().equals(r.getReferralId())).findFirst().orElseThrow();
        assertNull(withoutReception.getReceptionAt()); assertEquals("نامشخص",withoutReception.getSubModuleName());
        when(modules.findAllById(anySet())).thenReturn(Collections.emptyList());
        assertEquals("نامشخص",service.journey(user,null,areaId,patientId).get(0).getModuleName());
    }
    @Test void pdfUsesEscapedSameRowsAndPatientHeader() {
        duty("owner"); Patient patient = Patient.builder().name("<script> & بیمار").patientNo("TEST").build();
        when(patients.findById(patientId)).thenReturn(Optional.of(patient));
        when(converter.convertHtmlToPdf(any())).thenAnswer(call -> {
            String html = call.getArgument(0);
            assertTrue(html.contains("&lt;script&gt; &amp;")); assertFalse(html.contains("<script>"));
            assertTrue(html.contains("TEST")); assertTrue(html.contains("{PAGENO}"));
            assertTrue(html.contains("مراجعه‌ای ثبت نشده است"));
            return new byte[]{1};
        });
        assertArrayEquals(new byte[]{1},service.pdf(user,null,areaId,patientId));
    }
    @Test void multipagePdfTemplateContainsEveryRowInOrder() throws Exception {
        List<PatientJourneyRow> rows = new ArrayList<>();
        for (int i = 0; i < 160; i++) rows.add(PatientJourneyRow.builder()
                .moduleName("پزشکی آزمایشی " + i).subModuleName("زیرماژول آزمایشی")
                .doctorName("پزشک آزمایشی").referAt(LocalDateTime.of(2026,10,20,10,30))
                .fillFormAt(LocalDateTime.of(2026,10,20,10,45)).build());
        String html = PatientJourneyService.html(Patient.builder().name("بیمار آزمایشی").patientNo("SYNTHETIC").build(), "اردوی آزمایشی", "منطقه آزمایشی", rows);
        assertTrue(html.indexOf("پزشکی آزمایشی 0") > html.indexOf("پزشکی آزمایشی 159"));
        assertTrue(html.contains("class='band'"));
        assertTrue(html.contains("data:image/png;base64,"));
        String preview = System.getProperty("journey.previewHtml");
        if (preview != null) java.nio.file.Files.writeString(java.nio.file.Path.of(preview), html);
    }

    @Test void referralOrderIsIndependentOfReceptionTimeAndIncludesWaitingReferrals() {
        duty("dispatcher");
        LocalDateTime now = LocalDateTime.now();
        PatientReferral old = (PatientReferral) PatientReferral.builder().moduleId(moduleId).recepted(true).receptedAt(now).build().createId();
        PatientReferral pending = (PatientReferral) PatientReferral.builder().moduleId(moduleId).recepted(false).receptedAt(now.minusHours(4)).build().createId();
        org.springframework.test.util.ReflectionTestUtils.setField(old, "createdAt", now.minusHours(2));
        org.springframework.test.util.ReflectionTestUtils.setField(pending, "createdAt", now.minusHours(1));
        registration.setReferrals(List.of(old,pending));
        Module module = Module.builder().name("پزشکی").icon("icon-doctor").build(); module.setId(moduleId);
        when(modules.findAllById(anySet())).thenReturn(List.of(module));
        List<PatientJourneyRow> rows = service.journey(user,null,areaId,patientId);
        assertEquals(pending.getId().toHexString(),rows.get(0).getReferralId());
        assertEquals(now.minusHours(1),rows.get(0).getReferAt());
        assertFalse(rows.get(0).isRecepted());
        assertEquals("icon-doctor", rows.get(0).getModuleIcon());
        String html = PatientJourneyService.html(Patient.builder().name("آزمایشی").build(), "اردو", "منطقه", rows);
        assertTrue(html.contains("زمان ارجاع")); assertTrue(html.contains("پذیرش نشده")); assertTrue(html.contains("پذیرش شده"));
        assertFalse(html.contains("<th>زمان پذیرش</th>"));
    }

    @Test void pdfTimelineKeepsLongEscapedDetailsAndSupportsUnknownIcons() throws Exception {
        List<PatientJourneyRow> rows = new ArrayList<>();
        for (int i=0; i<7; i++) rows.add(PatientJourneyRow.builder().moduleName("بخش آزمایشی " + i)
                .moduleIcon(i == 0 ? "icon-doctor" : i == 1 ? "icon-laboratory" : "unknown-icon")
                .subModuleName("زیربخش آزمایشی با عنوان طولانی برای بررسی فاصله متن از مسیر و شکستن خطوط <script>")
                .doctorName("پزشک & آزمایشی").recepted(i % 2 == 0)
                .referAt(LocalDateTime.of(2026,11,5,10,20)).fillFormAt(LocalDateTime.of(2026,11,5,10,40)).build());
        String html = PatientJourneyService.html(Patient.builder().name("بیمار آزمایشی").patientNo("SYNTHETIC").build(), "اردو", "منطقه", rows);
        assertTrue(html.contains("&lt;script&gt;")); assertFalse(html.contains("<script>"));
        assertTrue(html.contains("پزشک &amp; آزمایشی"));
        assertTrue(html.contains("اولین ثبت فرم")); assertTrue(html.contains("زمان ارجاع"));
        assertTrue(html.contains("پذیرش نشده")); assertTrue(html.contains("پذیرش شده"));
        assertEquals(3,html.split("class='band'",-1).length-1);
        assertTrue(html.contains("<!--pdf-chunk-->"));
        String preview = System.getProperty("journey.previewHtml");
        if (preview != null) java.nio.file.Files.writeString(java.nio.file.Path.of(preview+".short.html"),html);
    }

    @Test void screeningMetadataGroupsExistingReferralsWithoutLosingOtherStages() throws Exception {
        duty("owner");
        List<Module> definitions = new ArrayList<>();
        List<PatientReferral> referrals = new ArrayList<>();
        for (String name : List.of("غربالگری پایه", "پزشکی", "غربالگری دندانپزشکی", "غربالگری روان")) {
            Module module = Module.builder().name(name).build(); module.setId(new ObjectId());
            definitions.add(module);
            referrals.add((PatientReferral)PatientReferral.builder().moduleId(module.getId()).build().createId());
        }
        registration.setReferrals(referrals);
        when(modules.findAllById(anySet())).thenReturn(definitions);
        List<PatientJourneyRow> rows = service.journey(user,null,areaId,patientId);
        assertEquals(3, rows.stream().filter(r -> "SCREENING".equals(r.getParallelGroup())).count());
        assertNull(rows.stream().filter(r -> "پزشکی".equals(r.getModuleName())).findFirst().orElseThrow().getParallelGroup());
        List<List<PatientJourneyRow>> stages = PatientJourneyStages.group(rows);
        assertEquals(2, stages.size());
        assertEquals(4, stages.stream().mapToInt(List::size).sum());
        String html = PatientJourneyService.html(Patient.builder().name("آزمایشی").build(), "اردو", "منطقه", rows);
        assertEquals(1, html.split("data-parallel-group='SCREENING'", -1).length - 1);
        for (Module module : definitions) assertTrue(html.contains(module.getName()));
        if (System.getProperty("journey.previewHtml") != null)
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("journey.previewHtml") + ".parallel.html"), html);
        if (System.getProperty("journey.previewHtml") != null)
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("journey.previewHtml") + ".parallel.html"), html);
        if (System.getProperty("journey.previewHtml") != null)
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("journey.previewHtml") + ".parallel.html"), html);
        if (System.getProperty("journey.previewHtml") != null)
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("journey.previewHtml") + ".parallel.html"), html);
        if (System.getProperty("journey.previewHtml") != null)
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("journey.previewHtml") + ".parallel.html"), html);
        if (System.getProperty("journey.previewHtml") != null)
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("journey.previewHtml") + ".parallel.html"), html);
    }

    @Test void groupingKeepsSubmodulesAndRepeatedReferralVisits() {
        PatientJourneyRow first = PatientJourneyRow.builder().parallelGroup("SCREENING").referralId("one").subModuleId("a").build();
        PatientJourneyRow other = PatientJourneyRow.builder().parallelGroup("SCREENING").referralId("two").build();
        PatientJourneyRow sub = PatientJourneyRow.builder().parallelGroup("SCREENING").referralId("one").subModuleId("b").build();
        PatientJourneyRow ordinary = PatientJourneyRow.builder().referralId("three").build();
        List<List<PatientJourneyRow>> stages = PatientJourneyStages.group(List.of(first, ordinary, other, sub));
        assertEquals(List.of(first, sub, other), stages.get(1));
        assertEquals(List.of(ordinary), stages.get(0));
    }

}
