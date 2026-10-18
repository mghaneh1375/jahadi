package four.group.jahadi.Repository.Area.impl;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import four.group.jahadi.Models.ObjectIdSerialization;
import lombok.Data;
import org.bson.types.ObjectId;

@Data
public class GroupPatientAreaOption {
    @JsonSerialize(using = ObjectIdSerialization.class)
    private ObjectId areaId;
    private String areaName;
    private String tripName;
    private String city;
}
