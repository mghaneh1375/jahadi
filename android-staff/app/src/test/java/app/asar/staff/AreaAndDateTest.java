package app.asar.staff;

import static org.junit.Assert.*;

import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AreaAndDateTest {
  @Test
  public void ownedAreasAreIncludedWithoutMembershipAndDuplicatesAreRemoved() throws Exception {
    JSONArray assigned =
        new JSONArray(
            "[{\"id\":\"trip\",\"areas\":[{\"id\":\"volunteer-area\",\"ownerId\":\"other\"}]}]");
    JSONArray owned =
        new JSONArray(
            "[{\"id\":\"trip\",\"areas\":[{\"id\":\"owned-area\",\"ownerId\":\"self\"}]}]");
    JSONArray result = AreaDiscovery.merge(assigned, owned, assigned);
    assertEquals(1, result.length());
    assertEquals(2, result.getJSONObject(0).getJSONArray("areas").length());
    assertEquals(1, assigned.getJSONObject(0).getJSONArray("areas").length());
  }

  @Test
  public void patientBirthdayRoundTripsJalaliWithoutChangingTheDay() {
    long millis = StaffDates.patientBirthMillis("۱۳۸۰/۰۱/۰۱ - 00:00");
    assertTrue(millis > 0);
    assertEquals(
        java.time.LocalDate.of(2001, 3, 21),
        java.time.Instant.ofEpochMilli(millis)
            .atZone(java.time.ZoneId.of("Asia/Tehran"))
            .toLocalDate());
    assertEquals(0, StaffDates.patientBirthMillis("bad date"));
  }
}
