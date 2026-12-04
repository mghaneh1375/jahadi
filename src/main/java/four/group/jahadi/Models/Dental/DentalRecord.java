package four.group.jahadi.Models.Dental;

import java.util.*;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document("dental_record")
public class DentalRecord {

    @Id
    private String id;

    @Version
    private long version;

    private String registrationId;
    private String areaId;
    private String patientId;
    private String moduleId;
    private String dentition = "ADULT";
    private String reason = "";
    private boolean diseaseHistory;
    private String diseaseDescription = "";
    private String medications = "";
    private int imagingCount;
    private String consentText;
    private String consentPatientName;
    private String consentAt;
    private String consentBy;
    private String consentSource;
    @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = four.group.jahadi.Models.ObjectIdSerialization.class)
    private org.bson.types.ObjectId consentReceiptId;
    private List<Action> actions = new ArrayList<>();
    private List<Image> images = new ArrayList<>();

    @Data
    public static class Action {

        private String id;
        private Integer tooth;
        private String type;
        private boolean done;
        private String surgeryType;
        private Integer canals;
        private String material;
        private Integer surfaces;
        private String notes;
        private String clinicianId;
        private String clinicianName;
        private String createdAt;
        private String updatedBy;
        private String updatedAt;
    }

    @Data
    public static class Image {

        private String id;
        private int tooth;
        private String contentType;
        private String createdAt;
        private String uploadedBy;
    }
}
