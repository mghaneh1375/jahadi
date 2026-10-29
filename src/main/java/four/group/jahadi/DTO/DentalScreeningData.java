package four.group.jahadi.DTO;

import javax.validation.constraints.*;
import lombok.Data;

@Data
public class DentalScreeningData {

    @NotNull
    private Long version;

    @NotNull
    @Pattern(regexp = "ADULT|CHILD")
    private String dentition;

    @Size(max = 4000)
    private String reason;

    private boolean diseaseHistory;

    @Size(max = 4000)
    private String diseaseDescription;

    @Size(max = 4000)
    private String medications;

    @Min(0)
    @Max(10000)
    private int imagingCount;

    private boolean acceptTerms;
}
