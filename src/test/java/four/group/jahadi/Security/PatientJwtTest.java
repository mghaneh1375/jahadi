package four.group.jahadi.Security;

import static org.junit.jupiter.api.Assertions.*;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PatientJwtTest {
  @Test
  void patientTokensAreSignedRevocableAndDoNotContainSessionCounters() {
    JwtTokenProvider provider = new JwtTokenProvider();
    JwtTokenBlacklist blacklist = new JwtTokenBlacklist();
    MyUserDetails details =
        new MyUserDetails() {
          @Override
          public String getSharedKeyBytes() {
            return JwtAuthenticationTest.KEY;
          }
        };
    ReflectionTestUtils.setField(details, "blacklist", blacklist);
    ReflectionTestUtils.setField(provider, "myUserDetails", details);
    ReflectionTestUtils.setField(provider, "blacklist", blacklist);
    ObjectId patient = new ObjectId();
    String first = provider.createPatientToken("synthetic", patient);
    var claims = provider.patientClaims(first);
    assertEquals(patient.toHexString(), claims.get("id"));
    assertFalse(claims.containsKey("generation"));
    assertFalse(claims.containsKey("tokenVersion"));
    assertEquals(
        "PATIENT",
        provider.getAuthentication(first).getAuthorities().iterator().next().getAuthority());
    assertThrows(RuntimeException.class, () -> provider.patientClaims(first + "tampered"));
    provider.revokePatientTokens(patient);
    assertThrows(RuntimeException.class, () -> provider.patientClaims(first));
    String second = provider.createPatientToken("synthetic", patient);
    assertDoesNotThrow(() -> provider.patientClaims(second));
    provider.revokePatientTokens(patient);
    assertThrows(RuntimeException.class, () -> provider.patientClaims(second));
    String third = provider.createPatientToken("synthetic", patient);
    provider.removeTokenFromCache(third);
    assertThrows(RuntimeException.class, () -> provider.patientClaims(third));
  }

  @Test
  void bucket4jThrottlesWithoutDatabaseCounters() {
    PatientLoginRateLimiter limiter = new PatientLoginRateLimiter();
    for (int i = 0; i < 5; i++) limiter.check("patient", "ip");
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> limiter.check("patient", "ip"));
    assertDoesNotThrow(() -> limiter.check("other", "ip"));
  }
}
