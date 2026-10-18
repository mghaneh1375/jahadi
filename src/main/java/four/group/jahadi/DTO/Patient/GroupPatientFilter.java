package four.group.jahadi.DTO.Patient;

import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.Sex;
import lombok.Data;
import org.bson.types.ObjectId;

import javax.validation.constraints.Size;

@Data
public class GroupPatientFilter {
    private ObjectId tripId;
    private ObjectId areaId;
    private AgeType ageType;
    private Sex sex;
    @Size(max = 120)
    private String city;
    @Size(max = 200)
    private String name;
    @Size(max = 100)
    private String identifier;
    @Size(max = 200)
    private String search;
}
