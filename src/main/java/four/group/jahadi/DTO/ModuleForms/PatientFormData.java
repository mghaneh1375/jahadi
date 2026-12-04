package four.group.jahadi.DTO.ModuleForms;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PatientFormData {
    private ObjectId questionId;
    private Object answer;
    private String desc;
    private String report;
    private String reason;
    private String time;
    private String sampleInfoDesc;
    private Integer fileIndex;
    /** Preserve only an already stored file on this question in the current patient/form. */
    private boolean retainExistingFile;
    private String existingFileToken;

    public PatientFormData(ObjectId questionId, Object answer, String desc, String report,
            String reason, String time, String sampleInfoDesc, Integer fileIndex) {
        this(questionId, answer, desc, report, reason, time, sampleInfoDesc, fileIndex, false, null);
    }
}
