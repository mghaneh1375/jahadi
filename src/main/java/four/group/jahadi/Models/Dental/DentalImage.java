package four.group.jahadi.Models.Dental;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document("dental_image")
public class DentalImage {

    @Id
    private String id;

    private String recordId;
    private String contentType;
    private byte[] bytes;
}
