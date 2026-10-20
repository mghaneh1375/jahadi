package four.group.jahadi.Security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.util.Date;
import java.util.Map;

import static four.group.jahadi.Utility.StaticValues.TOKEN_EXPIRATION_MSEC;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtTokenBlacklistTest {
    private final long now = 1_700_000_000_000L;
    private final Clock clock = mock(Clock.class);
    private final JwtTokenBlacklist blacklist = new JwtTokenBlacklist(clock);
    private final ObjectId user = new ObjectId(), group = new ObjectId();

    @Test
    void logoutOnlyBlocksTheSpecifiedSessionUntilItsActualExpiration() {
        when(clock.millis()).thenReturn(now);
        Claims first = claims("first", now + 10_000), second = claims("second", now + 20_000);
        blacklist.revokeToken(first);
        assertTrue(blacklist.isRevoked(first));
        assertFalse(blacklist.isRevoked(second));
        when(clock.millis()).thenReturn(now + 9_999);
        assertTrue(blacklist.isRevoked(first));
        when(clock.millis()).thenReturn(now + 10_000);
        assertFalse(blacklist.isRevoked(first));
        assertTrue(entries().isEmpty());
    }

    @Test
    void scheduledCleanupRemovesExpiredEntriesEvenWithoutIncomingRequests() {
        when(clock.millis()).thenReturn(now);
        blacklist.revokeToken(claims("first", now + 10_000));
        Claims second = claims("second", now + 20_000);
        blacklist.revokeToken(second);
        when(clock.millis()).thenReturn(now + 10_000);
        blacklist.removeExpired();
        assertEquals(1, entries().size());
        assertTrue(blacklist.isRevoked(second));
        when(clock.millis()).thenReturn(now + 20_000);
        blacklist.removeExpired();
        assertTrue(entries().isEmpty());
    }

    @Test
    void repeatedLogoutDoesNotExtendTheTokensExpirationOrAddDuplicateEntries() {
        when(clock.millis()).thenReturn(now);
        Claims claims = claims("first", now + 10_000);
        blacklist.revokeToken(claims);
        when(clock.millis()).thenReturn(now + 5_000);
        blacklist.revokeToken(claims);
        assertEquals(1, entries().size());
        when(clock.millis()).thenReturn(now + 10_000);
        blacklist.removeExpired();
        assertTrue(entries().isEmpty());
    }

    @Test
    void alreadyExpiredTokensAreNotRetained() {
        when(clock.millis()).thenReturn(now);
        blacklist.revokeToken(claims("expired", now));
        assertTrue(entries().isEmpty());
    }

    @Test
    void groupRevocationCoversAllItsSessionsButAllowsFreshDetachedAndUnrelatedSessions() {
        when(clock.millis()).thenReturn(now);
        blacklist.revokeGroup(group);
        Claims owner = claims("owner", now + 10_000), member = claims("member", now + 20_000);
        member.put("id", new ObjectId().toHexString());
        assertTrue(blacklist.isRevoked(owner));
        assertTrue(blacklist.isRevoked(member));
        member.remove("groupId");
        assertFalse(blacklist.isRevoked(member));
        member.put("groupId", new ObjectId().toHexString());
        assertFalse(blacklist.isRevoked(member));
    }

    @Test
    void ownerRevocationAlsoCoversTokensWithoutAGroupAndNeverBlocksTheReplacementAccount() {
        when(clock.millis()).thenReturn(now);
        blacklist.revokeUser(user);
        Claims owner = claims("owner", now + 10_000);
        owner.remove("groupId");
        assertTrue(blacklist.isRevoked(owner));
        Claims replacement = claims("replacement", now + 10_000);
        replacement.put("id", new ObjectId().toHexString());
        assertFalse(blacklist.isRevoked(replacement));
    }

    @Test
    void userAndGroupEntriesExpireAfterTheMaximumLifetimeOfPreviouslyIssuedTokens() {
        when(clock.millis()).thenReturn(now);
        blacklist.revokeUser(user);
        blacklist.revokeGroup(group);
        Claims owner = claims("owner", now + TOKEN_EXPIRATION_MSEC);
        Claims member = claims("member", now + TOKEN_EXPIRATION_MSEC);
        member.put("id", new ObjectId().toHexString());
        when(clock.millis()).thenReturn(now + TOKEN_EXPIRATION_MSEC - 1);
        assertTrue(blacklist.isRevoked(owner));
        assertTrue(blacklist.isRevoked(member));
        when(clock.millis()).thenReturn(now + TOKEN_EXPIRATION_MSEC);
        blacklist.removeExpired();
        assertTrue(entries().isEmpty());
    }

    private Claims claims(String session, long expiresAt) {
        Claims claims = Jwts.claims().setId(session).setSubject("synthetic-user")
                .setIssuedAt(new Date(now)).setExpiration(new Date(expiresAt));
        claims.put("id", user.toHexString());
        claims.put("groupId", group.toHexString());
        return claims;
    }

    private Map<?, ?> entries() {
        return (Map<?, ?>) ReflectionTestUtils.getField(blacklist, "entries");
    }
}
