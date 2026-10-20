package four.group.jahadi.Models;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import four.group.jahadi.Enums.Color;
import four.group.jahadi.Models.Area.Area;
import lombok.*;
import org.springframework.data.annotation.Transient;
import org.springframework.data.annotation.AccessType;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.List;
import java.time.LocalDateTime;

import static four.group.jahadi.Utility.Utility.printNullableDate;
import static four.group.jahadi.Utility.Utility.printNullableField;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "group")
@Builder
public class Group extends ModelWithUser {

    @Indexed(unique=true)
    @AccessType(AccessType.Type.FIELD)
    private String name;

    @JsonIgnore
    @Field("deleted_name")
    private String deletedName;

    @JsonIgnore
    @Field("remove_at")
    private LocalDateTime removeAt;

    public String getName() {
        return removeAt != null && deletedName != null ? deletedName : name;
    }

    @Builder.Default
    @JsonSerialize(using = ColorSerialization.class)
    private Color color = Color.BLUE;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer code;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonSerialize(using = PicSerialization.class)
    private String pic;

    @Field("is_active")
    @Builder.Default
    @JsonProperty("isActive")
    private boolean isActive = true;

    @Transient
    @JsonInclude(JsonInclude.Include.NON_ABSENT)
    private List<Area> areas;

    @Transient
    @JsonInclude(JsonInclude.Include.NON_ABSENT)
    private Integer tripsCount;

    @Override
    public String toString() {
        return "{" +
                "\"name\":" + printNullableField(name) +
                ", \"color\":" + printNullableField(color) +
                ", \"code\":" + printNullableField(code) +
                ", \"pic\":" + printNullableField(pic) +
                ", \"isActive\":" + isActive +
                ", \"id\":" + printNullableField(this.getId()) +
                ", \"createdAt\":" + printNullableDate(this.getCreatedAt()) +
                ", \"owner\":" + printNullableField(this.getOwner()) +
                "}\n";
    }
}
