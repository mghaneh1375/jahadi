package four.group.jahadi.DTO;

import com.fasterxml.jackson.databind.ObjectMapper;
import four.group.jahadi.DTO.Patient.PatientData;
import four.group.jahadi.DTO.Patient.TrainFormData;
import four.group.jahadi.Enums.Module.Shepesh;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PatientInputValidationTest {
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private final Validator validator = FACTORY.getValidator();

    @AfterAll static void closeFactory() { FACTORY.close(); }

    @ParameterizedTest
    @ValueSource(strings = {"۰۹۱۲۰۰۰۰۰۰۰", "09120000000", "۰91۲۰0۰۰۰۰۰"})
    void patientJsonNormalizesPersianDigitsAndRetainsLeadingZeroes(String phone) throws Exception {
        String json = "{\"name\":\"Synthetic patient\",\"fatherName\":\"Synthetic parent\",\"sex\":\"FEMALE\","
                + "\"birthDate\":946684800000,\"phone\":\"" + phone + "\",\"identifier\":\"۰۰۱۲۳۴۵۶۷۸\","
                + "\"identifierType\":\"NATIONAL_CODE\",\"insurance\":\"NONE\"}";
        PatientData data = new ObjectMapper().readValue(json, PatientData.class);
        assertEquals("09120000000", data.getPhone());
        assertEquals("0012345678", data.getIdentifier());
        assertTrue(validator.validate(data).isEmpty());
        assertFalse(new ObjectMapper().valueToTree(data).has("ageType"));
    }

    @Test
    void missingPatientIdentityAndDemographicFieldsProduceFieldViolations() {
        Set<String> fields = validator.validate(new PatientData()).stream()
                .map(error -> error.getPropertyPath().toString()).collect(Collectors.toSet());
        assertTrue(fields.containsAll(Set.of("name", "fatherName", "sex", "birthDate", "phone", "identifier", "identifierType", "insurance")));
    }

    @ParameterizedTest
    @CsvSource({"10,3", "300,200", "160,64"})
    void screeningMeasurementLimitsIncludeTheirBoundaries(int height, int weight) {
        assertTrue(validator.validate(new TrainFormData(height, weight, Shepesh.NORMAL, false, false, null)).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"9,64,height", "301,64,height", "160,2,weight", "160,201,weight"})
    void outOfRangeScreeningMeasurementsAreRejectedOnTheCorrectField(int height, int weight, String field) {
        Set<String> fields = validator.validate(new TrainFormData(height, weight, Shepesh.NORMAL, false, false, null)).stream()
                .map(error -> error.getPropertyPath().toString()).collect(Collectors.toSet());
        assertEquals(Set.of(field), fields);
    }

    @Test
    void screeningRequiresExplicitMeasurementsStatusesAndPackageFlags() {
        Set<String> fields = validator.validate(new TrainFormData()).stream()
                .map(error -> error.getPropertyPath().toString()).collect(Collectors.toSet());
        assertEquals(Set.of("height", "weight", "shepesh", "recvCulturePackage", "recvShampoo"), fields);
    }

    @Test
    void screeningNotesAcceptTheLimitAndRejectLongerText() {
        TrainFormData data = new TrainFormData(160, 64, Shepesh.NORMAL, true, false, "x".repeat(1000));
        assertTrue(validator.validate(data).isEmpty());
        data.setDescription("x".repeat(1001));
        assertEquals("description", validator.validate(data).iterator().next().getPropertyPath().toString());
    }
}
