package four.group.jahadi.Security;

import java.security.*;
import java.security.spec.*;
import java.util.Base64;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PatientSignatures {
  private PatientSignatures() {}

  public static PublicKey decodeKey(String value) {
    try {
      PublicKey k =
          KeyFactory.getInstance("EC")
              .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(value)));
      java.security.interfaces.ECPublicKey ec = (java.security.interfaces.ECPublicKey) k;
      AlgorithmParameters p = AlgorithmParameters.getInstance("EC");
      p.init(new ECGenParameterSpec("secp256r1"));
      ECParameterSpec expected = p.getParameterSpec(ECParameterSpec.class);
      if (!ec.getParams().getOrder().equals(expected.getOrder()))
        throw new IllegalArgumentException();
      return k;
    } catch (Exception e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کلید P-256 نامعتبر");
    }
  }

  public static boolean verify(String publicKey, String payload, String signature) {
    try {
      Signature s = Signature.getInstance("SHA256withECDSA");
      s.initVerify(decodeKey(publicKey));
      s.update(Base64.getDecoder().decode(payload));
      return s.verify(Base64.getDecoder().decode(signature));
    } catch (Exception e) {
      return false;
    }
  }
}
