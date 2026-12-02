package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Patient.PatientJourneyRow;
import java.util.*;

/** Presentation grouping only: historical referrals do not record their source. */
public final class PatientJourneyStages {
    public static final String SCREENING = "SCREENING";
    private PatientJourneyStages() {}

    public static boolean isScreening(String name) {
        return "غربالگری پایه".equals(name) || "غربالگری دندانپزشکی".equals(name)
                || "غربالگری روان".equals(name);
    }

    public static List<List<PatientJourneyRow>> group(List<PatientJourneyRow> rows) {
        List<List<PatientJourneyRow>> stages = new ArrayList<>();
        Map<String, List<PatientJourneyRow>> groups = new LinkedHashMap<>();
        for (PatientJourneyRow row : rows) {
            String key = row.getParallelGroup();
            if (key == null) stages.add(new ArrayList<>(Collections.singletonList(row)));
            else {
                List<PatientJourneyRow> stage = groups.get(key);
                if (stage == null) {
                    stage = new ArrayList<>();
                    groups.put(key, stage);
                    stages.add(stage);
                }
                stage.add(row);
            }
        }
        // Keep submodule rows and repeated visits together under their referral.
        for (List<PatientJourneyRow> stage : groups.values()) {
            Map<String, List<PatientJourneyRow>> referrals = new LinkedHashMap<>();
            int missing = 0;
            for (PatientJourneyRow row : stage) {
                String key = row.getReferralId() == null ? "missing-" + missing++ : row.getReferralId();
                referrals.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            }
            stage.clear();
            referrals.values().forEach(stage::addAll);
        }
        Collections.reverse(stages);
        return stages;
    }
}
