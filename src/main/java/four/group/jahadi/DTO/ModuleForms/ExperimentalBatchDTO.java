package four.group.jahadi.DTO.ModuleForms;

import four.group.jahadi.Enums.Experiment;
import lombok.Getter;
import lombok.Setter;
import javax.validation.constraints.*;
import java.util.List;
import java.util.HashSet;

@Getter
@Setter
public class ExperimentalBatchDTO {
    @NotEmpty
    private List<@NotNull Experiment> experiments;
    @Size(max = 500)
    private String description;

    @AssertTrue(message = "هر خدمت را فقط یک بار انتخاب کنید")
    public boolean isDistinct() {
        return experiments == null || new HashSet<>(experiments).size() == experiments.size();
    }
}
