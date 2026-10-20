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
        return contains(tokenKey(claims), now)
                || contains("user:" + claims.get("id", String.class), now)
                || (claims.get("groupId") != null
                    && contains("group:" + claims.get("groupId", String.class), now));
    }

    @Scheduled(fixedDelay = 60000)
    public void removeExpired() {
        long now = clock.millis();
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
