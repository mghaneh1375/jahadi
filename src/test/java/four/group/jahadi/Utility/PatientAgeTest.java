package four.group.jahadi.Utility;

import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Exception.InvalidFieldsException;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class PatientAgeTest {
    @Test void twelfthGregorianBirthdayUsesTheExactDay() {
        LocalDateTime birth = LocalDate.of(2014, 10, 30).atTime(18, 45);
        assertEquals(AgeType.CHILD, PatientAge.classify(birth, LocalDate.of(2026, 10, 29)));
        assertEquals(AgeType.ADULT, PatientAge.classify(birth, LocalDate.of(2026, 10, 30)));
        assertEquals(AgeType.ADULT, PatientAge.classify(birth, LocalDate.of(2026, 10, 31)));
    }

    @Test void yearBoundaryDoesNotReplaceTheBirthdayCutoff() {
        LocalDateTime birth = LocalDate.of(2014, 1, 1).atStartOfDay();
        assertEquals(AgeType.CHILD, PatientAge.classify(birth, LocalDate.of(2025, 12, 31)));
        assertEquals(AgeType.ADULT, PatientAge.classify(birth, LocalDate.of(2026, 1, 1)));
    }

    @Test void leapBirthdayUsesLocalDatePlusYears() {
        LocalDateTime birth = LocalDate.of(2012, 2, 29).atStartOfDay();
        assertEquals(AgeType.CHILD, PatientAge.classify(birth, LocalDate.of(2024, 2, 28)));
        assertEquals(AgeType.ADULT, PatientAge.classify(birth, LocalDate.of(2024, 2, 29)));
        // 2100 is not leap: LocalDate.plusYears resolves February 29 to February 28.
        LocalDateTime centuryBirth = LocalDate.of(2088, 2, 29).atStartOfDay();
        assertEquals(AgeType.CHILD, PatientAge.classify(centuryBirth, LocalDate.of(2100, 2, 27)));
        assertEquals(AgeType.ADULT, PatientAge.classify(centuryBirth, LocalDate.of(2100, 2, 28)));
    }

    @Test void timestampsUseTehranRegardlessOfJvmTimezone() {
        assertEquals(LocalDate.of(2026, 10, 30).atStartOfDay(),
                PatientAge.birthDate(Instant.parse("2026-10-29T20:30:00Z").toEpochMilli()));
    }

    @Test void rejectsMissingAndFutureBirthdays() {
        LocalDate today = LocalDate.of(2026, 10, 30);
        assertThrows(InvalidFieldsException.class, () -> PatientAge.birthDate(null));
        assertThrows(InvalidFieldsException.class, () -> PatientAge.classify(null, today));
        assertThrows(InvalidFieldsException.class, () -> PatientAge.classify(today.plusDays(1).atStartOfDay(), today));
    }
}
