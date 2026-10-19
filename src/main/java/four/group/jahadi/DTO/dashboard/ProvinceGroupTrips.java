package four.group.jahadi.DTO.dashboard;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import four.group.jahadi.Models.ObjectIdSerialization;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ProvinceGroupTrips {
    @JsonSerialize(using = ObjectIdSerialization.class)
    private ObjectId groupId;
    private String groupName;
    private long tripCount;
}
