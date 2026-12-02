package four.group.jahadi.Routes.API;

import four.group.jahadi.Models.Dental.DentalImage;
import four.group.jahadi.Routes.Router;
import four.group.jahadi.Service.PatientPortalService;
import java.util.*;
import javax.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PatientPortalRoutes extends Router {
  private final PatientPortalService portal;

  private String token(HttpServletRequest r) {
    String h = r.getHeader("Authorization");
    return h != null && h.startsWith("Bearer ") ? h.substring(7) : "";
  }

  private String s(Map<String, Object> b, String k) {
    return Objects.toString(b.get(k), "");
  }

  @PostMapping("/api/patient/auth/availability")
  public Map<String, Object> availability(
      HttpServletRequest r, @RequestBody Map<String, Object> b) {
    return portal.availability(s(b, "identifier"), r.getRemoteAddr());
  }

  @PostMapping("/api/patient/auth/set-password")
  public Map<String, Object> setPassword(HttpServletRequest r, @RequestBody Map<String, Object> b) {
    return portal.setNewPassword(s(b, "identifier"), s(b, "password"), r.getRemoteAddr());
  }

  @PostMapping("/api/patient/auth/login")
  public Map<String, Object> login(HttpServletRequest r, @RequestBody Map<String, Object> b) {
    return portal.login(s(b, "identifier"), s(b, "password"), r.getRemoteAddr());
  }

  @PostMapping("/api/patient/auth/password")
  public Map<String, Object> password(HttpServletRequest r, @RequestBody Map<String, Object> b) {
    return portal.changePassword(token(r), s(b, "oldPassword"), s(b, "password"));
  }

  @PostMapping("/api/patient/auth/logout")
  public void logout(HttpServletRequest r) {
    portal.logout(token(r));
  }

  @GetMapping("/api/patient/me")
  public Map<String, Object> me(HttpServletRequest r) {
    return portal.me(token(r));
  }

  @GetMapping("/api/patient/areas")
  public List<Map<String, Object>> areas(HttpServletRequest r) {
    return portal.areas(token(r));
  }

  @GetMapping("/api/patient/areas/{registration}/visits")
  public List<Map<String, Object>> visits(HttpServletRequest r, @PathVariable String registration) {
    return portal.visits(token(r), registration);
  }

  @GetMapping("/api/patient/areas/{registration}/prescriptions")
  public List<Map<String, Object>> prescriptions(
      HttpServletRequest r, @PathVariable String registration) {
    return portal.prescriptions(token(r), registration);
  }

  @GetMapping("/api/patient/areas/{registration}/dental/{module}")
  public Map<String, Object> dental(
      HttpServletRequest r, @PathVariable String registration, @PathVariable String module) {
    return portal.dental(token(r), registration, module);
  }

  @GetMapping("/api/patient/areas/{registration}/dental/{module}/images/{image}")
  public ResponseEntity<byte[]> image(
      HttpServletRequest r,
      @PathVariable String registration,
      @PathVariable String module,
      @PathVariable String image) {
    DentalImage i = portal.image(token(r), registration, module, image);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(i.getContentType()))
        .header("Cache-Control", "private, no-store")
        .header("X-Content-Type-Options", "nosniff")
        .body(i.getBytes());
  }

  @GetMapping("/api/patient/keys")
  public List<Map<String, Object>> keys(HttpServletRequest r) {
    return portal.keys(token(r));
  }

  @DeleteMapping("/api/patient/keys/{id}")
  public void revoke(HttpServletRequest r, @PathVariable String id) {
    portal.revoke(token(r), id);
  }

  @PostMapping("/api/patient/challenges")
  public Map<String, Object> challenge(HttpServletRequest r, @RequestBody Map<String, Object> b) {
    return portal.challenge(
        token(r),
        s(b, "kind"),
        s(b, "publicKey"),
        s(b, "name"),
        s(b, "registrationId"),
        s(b, "moduleId"),
        s(b, "keyId"));
  }

  @PostMapping("/api/patient/challenges/{id}/complete")
  public Map<String, Object> complete(
      HttpServletRequest r, @PathVariable String id, @RequestBody Map<String, Object> b) {
    return portal.complete(token(r), id, s(b, "signature"));
  }

  @GetMapping("/api/patient/receipts")
  public List<Map<String, Object>> receipts(HttpServletRequest r) {
    return portal.receipts(token(r));
  }

  @GetMapping("/api/patient/receipts/{id}.pdf")
  public ResponseEntity<byte[]> receipt(HttpServletRequest r, @PathVariable String id) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header("Cache-Control", "private, no-store")
        .header("Content-Disposition", "attachment; filename=consent.pdf")
        .body(portal.receipt(token(r), id));
  }

  @PostMapping("/api/region/patient/portal/{area}/{patient}")
  public Map<String, Object> provision(
      HttpServletRequest r,
      @PathVariable ObjectId area,
      @PathVariable ObjectId patient,
      @RequestBody Map<String, Object> b) {
    return portal.provision(
        getId(r),
        area,
        patient,
        Boolean.TRUE.equals(b.get("reset")),
        Boolean.TRUE.equals(b.get("selfConsentEligible")));
  }
}
