package four.group.jahadi.Models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import four.group.jahadi.Enums.Experiment;
import lombok.Getter;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import java.util.List;
import java.util.stream.Collectors;

@Getter
@Setter
@Document(collection = "experiment_bookmark")
public class ExperimentBookmark extends Model {
    @JsonIgnore
    @Field("user_id")
    private ObjectId userId;
    private List<Experiment> experiments;
    private String description;

    public List<String> getExperimentLabels() {
        return experiments.stream().map(Experiment::getFaTranslate).collect(Collectors.toList());
    }
}
