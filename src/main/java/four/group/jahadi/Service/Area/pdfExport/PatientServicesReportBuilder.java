package four.group.jahadi.Service.Area.pdfExport;

import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.PatientExperiment;
import four.group.jahadi.Models.Area.PatientForm;
import four.group.jahadi.Models.Area.PatientReferral;
import four.group.jahadi.Models.Area.PatientsInArea;
import four.group.jahadi.Models.Area.TrainForm;
import four.group.jahadi.Models.ExternalReferralService;
import four.group.jahadi.Models.Model;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.PatientDrug;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.Area.PatientsDrugRepository;
import four.group.jahadi.Repository.ExternalReferralRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Utility.Utility;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class PatientServicesReportBuilder {

    private final PatientsDrugRepository patientsDrugRepository;
    private final ExternalReferralRepository externalReferralRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;

    public List<ModuleSection> build(Patient patient, List<PatientsInArea> records, List<Module> modules) {
        List<ObjectId> areaIds = records.stream()
                .map(PatientsInArea::getAreaId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (areaIds.isEmpty() || patient.getId() == null) return Collections.emptyList();

        // The selected patient registrations define the entire export scope.
        List<PatientDrug> drugs = present(patientsDrugRepository.findByPatientIdAndAreaIdIn(patient.getId(), areaIds))
                .stream().filter(drug -> patient.getId().equals(drug.getPatientId()) && areaIds.contains(drug.getAreaId()))
                .sorted(byCreatedAt()).collect(Collectors.toList());
        List<ExternalReferralService> services = present(externalReferralRepository.findByPatientIdAndAreaIdIn(patient.getId(), areaIds))
                .stream().filter(service -> patient.getId().equals(service.getPatientId()) && areaIds.contains(service.getAreaId()))
                .sorted(byCreatedAt()).collect(Collectors.toList());

        Map<ObjectId, String> areaNames = new HashMap<>();
        for (Trip trip : present(tripRepository.findAreaNamesByAreaIds(areaIds))) {
            for (Area area : present(trip.getAreas())) {
                if (areaIds.contains(area.getId())) areaNames.put(area.getId(), area.getName());
            }
        }
        Map<ObjectId, String> moduleNames = new HashMap<>();
        for (Module module : present(modules)) moduleNames.put(module.getId(), module.getName());

        Set<ObjectId> userIds = new LinkedHashSet<>();
        drugs.forEach(drug -> { userIds.add(drug.getDoctorId()); userIds.add(drug.getGiverId()); });
        services.forEach(service -> userIds.add(service.getCreatedBy()));
        Map<ObjectId, PatientForm> formsById = new HashMap<>();
        for (PatientsInArea record : records) {
            for (PatientReferral referral : present(record.getReferrals())) {
                present(referral.getExperiments()).forEach(experiment -> userIds.add(experiment.getDoctorId()));
                for (PatientForm form : present(referral.getForms())) {
                    if (form.getId() != null) formsById.put(form.getId(), form);
                }
            }
        }
        userIds.remove(null);
        Map<ObjectId, String> userNames = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User user : present(userRepository.findJustNameByIdsIn(new ArrayList<>(userIds)))) {
                userNames.put(user.getId(), user.getName());
            }
        }

        Map<ObjectId, List<VisitBlock>> training = new LinkedHashMap<>();
        Map<ObjectId, List<VisitBlock>> laboratory = new LinkedHashMap<>();
        for (PatientsInArea record : records) {
            if (record.getTrainForm() != null || Boolean.TRUE.equals(record.getTrained())) {
                addVisit(training, record.getAreaId(), renderTraining(record));
            }
            List<ExperimentWithModule> experiments = new ArrayList<>();
            for (PatientReferral referral : present(record.getReferrals())) {
                for (PatientExperiment experiment : present(referral.getExperiments())) {
                    experiments.add(new ExperimentWithModule(experiment, moduleNames.get(referral.getModuleId())));
                }
            }
            experiments.sort(Comparator.comparing(item -> item.experiment.getCreatedAt(),
                    Comparator.nullsLast(Comparator.naturalOrder())));
            if (!experiments.isEmpty()) {
                List<List<String>> rows = new ArrayList<>();
                for (ExperimentWithModule item : experiments) {
                    PatientExperiment experiment = item.experiment;
                    rows.add(Arrays.asList(
                            value(experiment.getExperiment() == null ? null : experiment.getExperiment().getFaTranslate()),
                            value(item.moduleName), userName(experiment.getDoctorId(), userNames),
                            value(date(experiment.getCreatedAt())), value(experiment.getDescription())));
                }
                addVisit(laboratory, record.getAreaId(), VisitBlock.builder()
                        .questions(Collections.singletonList(new TableRendered("درخواست‌های آزمایشگاه",
                                Arrays.asList("خدمت", "بخش درخواست‌کننده", "پزشک", "تاریخ درخواست", "علت درخواست"), rows)))
                        .build());
            }
        }

        Map<ObjectId, List<VisitBlock>> prescriptions = new LinkedHashMap<>();
        for (PatientDrug drug : drugs) {
            addVisit(prescriptions, drug.getAreaId(), renderDrug(drug, moduleNames, userNames));
        }
        Map<ObjectId, List<VisitBlock>> external = new LinkedHashMap<>();
        for (ExternalReferralService service : services) {
            addVisit(external, service.getAreaId(), renderExternalService(service,
                    formsById.get(service.getFormId()), moduleNames, userNames));
        }

        List<ModuleSection> sections = new ArrayList<>();
        addSection(sections, "آموزش و غربالگری", training, areaNames, 100);
        addSection(sections, "نسخه‌ها و داروهای تحویل‌شده", prescriptions, areaNames, 0);
        addSection(sections, "خدمات آزمایشگاه", laboratory, areaNames, 0);
        addSection(sections, "خدمات ارجاع به مراکز درمانی", external, areaNames, 0);
        return sections;
    }

    private VisitBlock renderTraining(PatientsInArea record) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(row("وضعیت آموزش", yesNo(record.getTrained())));
        rows.add(row("نوبت بیمار", record.getTurn()));
        rows.add(row("تاریخ ثبت پرونده در منطقه", date(record.getCreatedAt())));
        TrainForm form = record.getTrainForm();
        if (form != null) {
            rows.add(row("قد (سانتی‌متر)", form.getHeight()));
            rows.add(row("وزن (کیلوگرم)", form.getWeight()));
            Double bmi = form.getBMI();
            rows.add(row("BMI", bmi == null || !Double.isFinite(bmi) ? null
                    : BigDecimal.valueOf(bmi).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()));
            rows.add(row("وضعیت شپش", form.getShepesh() == null ? null : form.getShepesh().getFaTranslate()));
            rows.add(row("دریافت بسته فرهنگی", yesNo(form.getRecvCulturePackage())));
            rows.add(row("دریافت شامپو", yesNo(form.getRecvShampoo())));
            rows.add(row("توضیحات", form.getDescription()));
        }
        return VisitBlock.builder().questions(Collections.singletonList(details("اطلاعات آموزش و غربالگری", rows))).build();
    }

    private VisitBlock renderDrug(PatientDrug drug, Map<ObjectId, String> moduleNames, Map<ObjectId, String> userNames) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(row("داروی تجویزشده", drug.getDrugName()));
        rows.add(row("بخش تجویزکننده", drug.getModuleName() != null ? drug.getModuleName()
                : drug.getModuleId() == null ? "داروخانه" : moduleNames.get(drug.getModuleId())));
        rows.add(row("تعداد تجویزشده", drug.getSuggestCount()));
        rows.add(row("مقدار مصرف", drug.getAmountOfUse() == null ? null : drug.getAmountOfUse().getFaTranslate()));
        rows.add(row("طریقه مصرف", drug.getHowToUse() == null ? null : drug.getHowToUse().getFaTranslate()));
        rows.add(row("زمان مصرف", drug.getUseTime() == null ? null : drug.getUseTime().getFaTranslate()));
        rows.add(row("توضیحات نسخه", drug.getDescription()));
        rows.add(row("وضعیت تحویل", drug.isDedicated() ? "تحویل شده" : "تحویل نشده"));
        rows.add(row("داروی تحویل‌شده", drug.getGivenDrugName()));
        rows.add(row("تعداد تحویل‌شده", drug.getGiveCount()));
        rows.add(row("زمان تحویل", date(drug.getGiveAt())));
        rows.add(row("تحویل‌دهنده", userName(drug.getGiverId(), userNames)));
        rows.add(row("توضیحات تحویل", drug.getGiveDescription()));
        return VisitBlock.builder()
                .doctorName(drug.getDoctorId() == null ? null : userName(drug.getDoctorId(), userNames))
                .timeLabel("تاریخ ثبت نسخه").receptionTime(date(drug.getCreatedAt()))
                .questions(Collections.singletonList(details("اطلاعات نسخه دارو", rows))).build();
    }

    private VisitBlock renderExternalService(ExternalReferralService service, PatientForm form,
                                            Map<ObjectId, String> moduleNames, Map<ObjectId, String> userNames) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(row("خدمت ارائه‌شده", service.getService()));
        rows.add(row("بخش ارجاع‌دهنده", moduleNames.get(service.getModuleId())));
        rows.add(row("تاریخ ارائه خدمت", date(service.getDate())));
        rows.add(row("محل خدمت", service.getLocation()));
        if (form != null) {
            rows.add(row("وضعیت پیگیری ارجاع", form.getExternalReferralTrackingStatus() == null ? "تعیین نشده"
                    : form.getExternalReferralTrackingStatus().getFaTranslate()));
            rows.add(row("آخرین تغییر وضعیت پیگیری", date(form.getExternalReferralTrackingStatusLastModifiedAt())));
        }
        rows.add(row("هزینه کل", service.getTotalCost()));
        rows.add(row("پرداختی از بیمار", service.getUserPaid()));
        rows.add(row("پرداختی از جهادی", service.getJahadiPaid()));
        rows.add(row("هزینه کسرشده مرکز درمانی", service.getHospitalCost()));
        rows.add(row("توضیحات مراجعه", service.getComeDescription()));
        rows.add(row("توضیحات عدم مراجعه", service.getNotComingDescription()));
        rows.add(row("تعداد تماس پیگیری مراجعه", service.getComeCallingCount()));
        rows.add(row("تعداد تماس پیگیری عدم مراجعه", service.getNotComingCallingCount()));
        List<RenderedQuestion> questions = new ArrayList<>();
        questions.add(details("اطلاعات خدمت", rows));

        List<List<String>> payments = present(service.getPayments()).stream().sorted(byCreatedAt())
                .map(payment -> Arrays.asList(value(date(payment.getDate())), value(payment.getAmount()),
                        value(payment.getCardNo()), value(payment.getAction())))
                .collect(Collectors.toList());
        if (!payments.isEmpty()) questions.add(new TableRendered("تاریخچه پرداخت به بیمار",
                Arrays.asList("تاریخ پرداخت", "مبلغ", "شماره کارت", "شرح پرداخت"), payments));

        List<List<String>> calls = present(service.getCallHistories()).stream().sorted(byCreatedAt())
                .map(call -> Arrays.asList(value(call.getCounter()), value(date(call.getCreatedAt())),
                        yesNo(call.getAnswered()), value(call.getDescription())))
                .collect(Collectors.toList());
        if (!calls.isEmpty()) questions.add(new TableRendered("تاریخچه تماس‌های پیگیری",
                Arrays.asList("نوبت تماس", "تاریخ ثبت تماس", "پاسخ داده شد", "توضیحات"), calls));

        return VisitBlock.builder()
                .doctorLabel("ثبت‌کننده").doctorName(service.getCreatedBy() == null ? null : userName(service.getCreatedBy(), userNames))
                .timeLabel("تاریخ ثبت خدمت").receptionTime(date(service.getCreatedAt()))
                .questions(questions).build();
    }

    private void addSection(List<ModuleSection> sections, String title,
                            Map<ObjectId, List<VisitBlock>> visitsByArea, Map<ObjectId, String> areaNames, int priority) {
        if (visitsByArea.isEmpty()) return;
        List<SubModuleSection> subModules = new ArrayList<>();
        visitsByArea.forEach((areaId, visits) -> subModules.add(SubModuleSection.builder()
                .title("منطقه: " + areaNames.getOrDefault(areaId, String.valueOf(areaId)))
                .visits(visits).build()));
        sections.add(ModuleSection.builder().title(title).priority(priority)
                .subModules(subModules).build());
    }

    private void addVisit(Map<ObjectId, List<VisitBlock>> visits, ObjectId areaId, VisitBlock visit) {
        if (areaId != null) visits.computeIfAbsent(areaId, key -> new ArrayList<>()).add(visit);
    }

    private TableRendered details(String title, List<List<String>> rows) {
        return new TableRendered(title, Arrays.asList("شرح", "مقدار"), rows);
    }

    private List<String> row(String label, Object item) {
        return Arrays.asList(label, value(item));
    }

    private String userName(ObjectId userId, Map<ObjectId, String> names) {
        return value(names.get(userId));
    }

    private String value(Object item) {
        return item == null || item.toString().trim().isEmpty() ? "-" : item.toString();
    }

    private String yesNo(Boolean item) {
        return item == null ? "-" : item ? "بله" : "خیر";
    }

    private String date(LocalDateTime date) {
        return date == null ? null : Utility.convertUTCDateToJalali(date);
    }

    private static <T extends Model> Comparator<T> byCreatedAt() {
        return Comparator.comparing(Model::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private static <T> List<T> present(List<T> items) {
        return items == null ? Collections.emptyList() : items.stream().filter(Objects::nonNull).collect(Collectors.toList());
    }

    @RequiredArgsConstructor
    private static class ExperimentWithModule {
        final PatientExperiment experiment;
        final String moduleName;
    }
}
