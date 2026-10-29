package four.group.jahadi.Service.Area;

import static org.junit.jupiter.api.Assertions.*;

import four.group.jahadi.Models.Dental.DentalRecord;
import org.junit.jupiter.api.Test;

class DentalValidationTest {

    @Test
    void fdiIncludesWisdomAndPrimaryTeeth() {
        for (int q = 1; q <= 4; q++) for (int n = 1; n <= 8; n++) assertTrue(
            DentalService.validTooth("ADULT", q * 10 + n)
        );
        for (int q = 5; q <= 8; q++) for (int n = 1; n <= 5; n++) assertTrue(
            DentalService.validTooth("CHILD", q * 10 + n)
        );
        for (int n : new int[] { 0, 10, 19, 49, 51, 85, 99 })
            assertFalse(DentalService.validTooth("ADULT", n));
        assertFalse(DentalService.validTooth("CHILD", 56));
    }

    @Test
    void adultAndChildActionRules() {
        var r = new DentalRecord();
        var a = new DentalRecord.Action();
        a.setType("SSC");
        a.setTooth(11);
        assertThrows(RuntimeException.class, () ->
            DentalService.validateAction(r, a)
        );
        r.setDentition("CHILD");
        a.setTooth(51);
        assertDoesNotThrow(() -> DentalService.validateAction(r, a));
        a.setType("ROOT_CANAL");
        assertThrows(RuntimeException.class, () ->
            DentalService.validateAction(r, a)
        );
    }

    @Test
    void wholeMouthActionsRequireNoTooth() {
        var r = new DentalRecord();
        var a = new DentalRecord.Action();
        a.setType("SCALING");
        assertDoesNotThrow(() -> DentalService.validateAction(r, a));
        a.setTooth(11);
        assertThrows(RuntimeException.class, () ->
            DentalService.validateAction(r, a)
        );
    }

    @Test
    void restorationNeedsValidMaterialAndSurfaceCount() {
        var r = new DentalRecord();
        var a = new DentalRecord.Action();
        a.setType("RESTORATION");
        a.setTooth(11);
        a.setMaterial("COMPOSITE");
        a.setSurfaces(0);
        assertThrows(RuntimeException.class, () ->
            DentalService.validateAction(r, a)
        );
        a.setSurfaces(5);
        assertDoesNotThrow(() -> DentalService.validateAction(r, a));
        a.setSurfaces(6);
        assertThrows(RuntimeException.class, () ->
            DentalService.validateAction(r, a)
        );
    }
}
