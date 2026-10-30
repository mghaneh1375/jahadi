package four.group.jahadi.Utility;

import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Exception.InvalidFieldsException;
import java.time.*;

public final class PatientAge {
    private PatientAge() {}

    public static LocalDateTime birthDate(Long timestamp) {
        if (timestamp == null) throw new InvalidFieldsException("تاریخ تولد الزامی است");
        return Instant.ofEpochMilli(timestamp).atZone(Utility.tehranZoneId).toLocalDate().atStartOfDay();
    }

    public static AgeType classify(LocalDateTime birthDate) {
        return classify(birthDate, LocalDate.now(Utility.tehranZoneId));
    }

    public static AgeType classify(LocalDateTime birthDate, LocalDate today) {
        if (birthDate == null || birthDate.toLocalDate().isAfter(today)) {
            throw new InvalidFieldsException("تاریخ تولد معتبر نیست");
        }
        LocalDate adultFrom = birthDate.toLocalDate().plusYears(12);
        return today.isBefore(adultFrom) ? AgeType.CHILD : AgeType.ADULT;
    }
}
