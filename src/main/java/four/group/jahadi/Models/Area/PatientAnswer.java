package four.group.jahadi.Models.Area;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import four.group.jahadi.Models.ObjectIdSerialization;
import four.group.jahadi.Models.PatientDocSerialization;
import lombok.*;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Field;

import static four.group.jahadi.Utility.Utility.printNullableField;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PatientAnswer {

    @Field("question_id")
    @JsonSerialize(using = ObjectIdSerialization.class)
    private ObjectId questionId;
    private Object answer;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Field("uploaded_file")
    @JsonSerialize(using = PatientDocSerialization.class)
    private String uploadedFile;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String desc;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String report;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String reason;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String time;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Field("sample_info_desc")
    private String sampleInfoDesc;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Field("additional_uploaded_file")
    @JsonSerialize(using = PatientDocSerialization.class)
    private String additionalUploadedFile;

    /** Identifies an existing attachment without accepting a client supplied storage filename. */
    @org.springframework.data.annotation.Transient
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String getExistingFileToken() {
        if (uploadedFile == null && additionalUploadedFile == null) return null;
        try {
            String payload = String.valueOf(questionId) + "\n" + String.valueOf(uploadedFile)
                + "\n" + String.valueOf(additionalUploadedFile);
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                java.security.MessageDigest.getInstance("SHA-256").digest(
                    payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    @Override
    public String toString() {
        return "{" +
                "\"questionId\":" + printNullableField(questionId) +
                ", \"answer\":" + printNullableField(answer) +
                ", \"uploadedFile\":" + printNullableField(uploadedFile) +
                ", \"desc\":" + printNullableField(desc) +
                ", \"report\":" + printNullableField(report) +
                ", \"reason\":" + printNullableField(reason) +
                ", \"time\":" + printNullableField(time) +
                ", \"sampleInfoDesc\":" + printNullableField(sampleInfoDesc) +
                ", \"additionalUploadedFile\":" + printNullableField(additionalUploadedFile) +
                '}';
    }
}
