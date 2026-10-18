package four.group.jahadi.Service.Area.pdfExport;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VisitBlock {
    private String doctorName;
    private String doctorLabel;
    private String receptionTime;
    private String timeLabel;
    private List<RenderedQuestion> questions;
}
