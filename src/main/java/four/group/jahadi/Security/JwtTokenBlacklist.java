package four.group.jahadi.Security;

import io.jsonwebtoken.Claims;
import org.bson.types.ObjectId;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static four.group.jahadi.Utility.StaticValues.TOKEN_EXPIRATION_MSEC;

@Component
public class JwtTokenBlacklist {
    private final ConcurrentMap<String, Long> entries = new ConcurrentHashMap<>();
    private final Clock clock;
    private final ConcurrentMap<ObjectId, Long> patientCutoffs = new ConcurrentHashMap<>();

    public void revokePatientTokens(ObjectId id) {
        patientCutoffs.compute(id, (key, previous) -> Math.max(clock.millis(), previous == null ? 0 : previous + 1));
    }

    public long patientTokenIssuedAt(ObjectId id) {
        return Math.max(clock.millis(), patientCutoffs.getOrDefault(id, -1L) + 1);
    }


    public JwtTokenBlacklist() {
        this(Clock.systemUTC());
    }

    JwtTokenBlacklist(Clock clock) {
        this.clock = clock;
    }

    public void revokeToken(Claims claims) {
        add(tokenKey(claims), claims.getExpiration().getTime());
    }

    public void revokeUser(ObjectId userId) {
        add("user:" + userId, clock.millis() + TOKEN_EXPIRATION_MSEC);
    }

    public void revokeGroup(ObjectId groupId) {
        add("group:" + groupId, clock.millis() + TOKEN_EXPIRATION_MSEC);
    }

    public boolean isRevoked(Claims claims) {
        long now = clock.millis();
        if (Boolean.TRUE.equals(claims.get("patientToken"))) {
            Number issued = (Number) claims.get("issuedAtMillis");
            String id = claims.get("id", String.class);
            if (issued == null || !ObjectId.isValid(id) || issued.longValue() <= patientCutoffs.getOrDefault(new ObjectId(id), -1L)) return true;
        }
        return contains(tokenKey(claims), now)
                || contains("user:" + claims.get("id", String.class), now)
                || (claims.get("groupId") != null
                    && contains("group:" + claims.get("groupId", String.class), now));
    }

    @Scheduled(fixedDelay = 60000)
    public void removeExpired() {
        long now = clock.millis();
        patientCutoffs.entrySet().removeIf(entry -> now - entry.getValue() > 86400000L);
        entries.forEach((key, expiresAt) -> {
            if (expiresAt <= now) entries.remove(key, expiresAt);
        });
    }

    private void add(String key, long expiresAt) {
        if (expiresAt > clock.millis()) entries.merge(key, expiresAt, Math::max);
    }

    private boolean contains(String key, long now) {
        Long expiresAt = entries.get(key);
        if (expiresAt == null) return false;
        if (expiresAt > now) return true;
        entries.remove(key, expiresAt);
        return false;
    }

    private String tokenKey(Claims claims) {
        if (claims.getId() != null) return "token:" + claims.getId();
        // Tokens issued before jti was added identify a session by user and issuance/expiry times.
        return "legacy-token:" + claims.get("id", String.class) + ":"
                + claims.getIssuedAt().getTime() + ":" + claims.getExpiration().getTime();
    }
}
