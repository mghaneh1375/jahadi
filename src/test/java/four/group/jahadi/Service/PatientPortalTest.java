package four.group.jahadi.Service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mongodb.client.*;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import org.bson.*;
import org.junit.jupiter.api.*;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.convert.*;

class PatientPortalTest {
  @Test
  void passwordPolicy() {
    for (String p : Arrays.asList("12345678", "abcdefgh", "ABCDEFG8", "Abcd123", "Abcdefgh"))
      assertThrows(RuntimeException.class, () -> PatientPortalService.validatePassword(p));
    assertDoesNotThrow(() -> PatientPortalService.validatePassword("Secure123"));
  }

  @Test
  void signatureBindsPayloadAndKey() throws Exception {
    KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
    g.initialize(new ECGenParameterSpec("secp256r1"));
    KeyPair k = g.generateKeyPair();
    String pub = Base64.getEncoder().encodeToString(k.getPublic().getEncoded()),
        payload = Base64.getEncoder().encodeToString("consent one".getBytes());
    Signature s = Signature.getInstance("SHA256withECDSA");
    s.initSign(k.getPrivate());
    s.update("consent one".getBytes());
    String sig = Base64.getEncoder().encodeToString(s.sign());
    assertTrue(PatientPortalService.verify(pub, payload, sig));
    assertFalse(
        PatientPortalService.verify(
            pub, Base64.getEncoder().encodeToString("consent two".getBytes()), sig));
    assertFalse(PatientPortalService.verify(pub, payload, "broken"));
  }
}
