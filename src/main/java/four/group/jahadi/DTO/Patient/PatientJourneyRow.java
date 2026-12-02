package four.group.jahadi.DTO.Patient;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import four.group.jahadi.Models.DateSerialization;
import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class PatientJourneyRow {
    private String parallelGroup;
    private String referralId;
    private String moduleId;
    private String moduleName;
    private String moduleIcon;
    private boolean recepted;

    @JsonSerialize(using = DateSerialization.class)
    private LocalDateTime referAt;
    private String subModuleId;
    private String subModuleName;
    private String doctorId;
    private String doctorName;

    @JsonSerialize(using = DateSerialization.class)
    private LocalDateTime receptionAt;

    @JsonSerialize(using = DateSerialization.class)
    private LocalDateTime fillFormAt;
}
