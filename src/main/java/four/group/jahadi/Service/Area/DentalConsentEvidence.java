package four.group.jahadi.Service.Area;

import four.group.jahadi.Models.Area.PatientsInArea;
import four.group.jahadi.Models.Dental.DentalRecord;
import four.group.jahadi.Models.Portal.PortalReceipt;
import four.group.jahadi.Repository.Portal.PortalReceiptRepository;
import four.group.jahadi.Security.PatientSignatures;
import java.time.Instant;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

/** Projects immutable signed evidence into the shared clinical view, without writing on GET. */
@Service
@RequiredArgsConstructor
public class DentalConsentEvidence {
  private final PortalReceiptRepository receipts;

  public DentalRecord apply(DentalRecord record, PatientsInArea registration) {
    if (record.getConsentAt() != null) return record;
    String text = record.getConsentText() == null ? DentalService.CONSENT : record.getConsentText();
    for (PortalReceipt receipt :
        receipts.findByAccountIdAndRegistrationIdAndModuleIdOrderByApprovedAtAsc(
            registration.getPatientId(),
            registration.getId(),
            new ObjectId(record.getModuleId()))) {
      if (!"consent".equals(receipt.getKind())
          || !Objects.equals(record.getId(), receipt.getRecordId())
          || !Objects.equals(text, receipt.getConsentText())
          || !validTime(receipt.getApprovedAt())
          || !PatientSignatures.verify(
              receipt.getPublicKey(), receipt.getPayload(), receipt.getSignature())) continue;
      record.setConsentText(receipt.getConsentText());
      record.setConsentAt(receipt.getApprovedAt());
      record.setConsentPatientName(receipt.getPatientName());
      record.setConsentBy(registration.getPatientId().toHexString());
      record.setConsentSource("PATIENT_MOBILE");
      record.setConsentReceiptId(receipt.getId());
      break;
    }
    return record;
  }

  private boolean validTime(String value) {
    try {
      Instant.parse(value);
      return true;
    } catch (RuntimeException e) {
      return false;
    }
  }
}
