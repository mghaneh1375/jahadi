package four.group.jahadi.Security;

import four.group.jahadi.Enums.Access;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class JwtAuthenticationTest {
    // Synthetic key: never read application secrets or application configuration.
    static final String KEY = Base64.getEncoder().encodeToString("backend-test-signing-key-only-1234567890".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private final JwtTokenProvider provider = new JwtTokenProvider();
    private final JwtTokenFilter filter = new JwtTokenFilter();
    private final ObjectId userId = new ObjectId(), groupId = new ObjectId();
    private final JwtTokenBlacklist blacklist = new JwtTokenBlacklist();

    @BeforeEach
    void setUp() {
        MyUserDetails details = new MyUserDetails() {
            @Override public String getSharedKeyBytes() { return KEY; }
        };
        ReflectionTestUtils.setField(details, "blacklist", blacklist);
        ReflectionTestUtils.setField(provider, "myUserDetails", details);
        ReflectionTestUtils.setField(provider, "blacklist", blacklist);
        ReflectionTestUtils.setField(filter, "jwtTokenProvider", provider);
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void issuedTokensRoundTripIdentityGroupAuthoritiesAndExpiration() {
        Date before = new Date();
        String token = provider.createToken("synthetic-user", List.of(Access.GROUP, Access.JAHADI), groupId, userId);
        Claims claims = Jwts.parser().setSigningKey(KEY).parseClaimsJws(token).getBody();
        assertEquals(userId.toHexString(), claims.get("id"));
        assertEquals(groupId.toHexString(), claims.get("groupId"));
        assertNotNull(claims.getId());
        assertEquals("synthetic-user", provider.getUsername(token));
        assertTrue(claims.getExpiration().after(before));
        assertTrue(claims.getIssuedAt().getTime() <= System.currentTimeMillis());
        Authentication auth = provider.getAuthentication(token);
        assertEquals("synthetic-user", auth.getName());
        assertEquals(List.of("GROUP", "JAHADI"), auth.getAuthorities().stream().map(Object::toString).collect(Collectors.toList()));
        assertTrue(auth.isAuthenticated());
    }

    @Test
    void usersWithoutAGroupCanAuthenticateAndTheFilterContinuesTheChain() throws Exception {
        String token = provider.createToken("synthetic-user", List.of(Access.JAHADI), null, userId);
        assertNull(Jwts.parser().setSigningKey(KEY).parseClaimsJws(token).getBody().get("groupId"));
        AtomicInteger calls = new AtomicInteger();
        filter.doFilter(request(token), new MockHttpServletResponse(), (req, res) -> calls.incrementAndGet());
        assertEquals(1, calls.get());
        assertEquals("synthetic-user", SecurityContextHolder.getContext().getAuthentication().getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "Basic abc", "bearer abc", "Bearer", "Bearer "})
    void missingOrUnsupportedAuthorizationDoesNotAuthenticate(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (!value.equals("missing")) request.addHeader("Authorization", value);
        assertFalse(filter.isAuth(request));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @ParameterizedTest
    @ValueSource(strings = {"malformed", "expired", "wrong-signature", "unknown-role"})
    void invalidTokensAreRejectedWithoutThrowingOrRetainingAuthentication(String kind) {
        String valid = provider.createToken("synthetic-user", List.of(Access.ADMIN), groupId, userId);
        assertTrue(filter.isAuth(request(valid)));
        String token;
        if (kind.equals("malformed")) token = "not-a-jwt";
        else if (kind.equals("wrong-signature")) {
            token = Jwts.builder().setSubject("attacker").signWith(SignatureAlgorithm.HS256,
                    Base64.getEncoder().encodeToString("another-test-key-1234567890".getBytes(java.nio.charset.StandardCharsets.UTF_8))).compact();
        } else if (kind.equals("expired")) {
            token = Jwts.builder().setSubject("expired").setExpiration(new Date(System.currentTimeMillis() - 60_000))
                    .signWith(SignatureAlgorithm.HS256, KEY).compact();
        } else {
            token = Jwts.builder().setSubject("unknown-role").setId(UUID.randomUUID().toString())
                    .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                    .claim("roles", List.of(java.util.Map.of("authority", "UNKNOWN")))
                    .signWith(SignatureAlgorithm.HS256, KEY).compact();
        }
        assertFalse(filter.isAuth(request(token)));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void logoutRevocationRejectsTheTokenAndClearsAuthentication() {
        String token = provider.createToken("synthetic-user", List.of(Access.JAHADI), groupId, userId);
        assertTrue(filter.isAuth(request(token)));
        provider.removeTokenFromCache(token);
        assertFalse(filter.isAuth(request(token)));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        // A new sign-in is a separate session, even when all other claims are identical.
        String fresh = provider.createToken("synthetic-user", List.of(Access.JAHADI), groupId, userId);
        assertNotEquals(token, fresh);
        assertTrue(filter.isAuth(request(fresh)));
    }

    private MockHttpServletRequest request(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "group"})
    void blacklistedUserOrGroupInvalidatesPreviouslyIssuedTokensWithoutRepositoryDependencies(String scope) {
        String token = provider.createToken("synthetic-user", List.of(Access.GROUP), groupId, userId);
        assertTrue(filter.isAuth(request(token)));
        if (scope.equals("user")) blacklist.revokeUser(userId);
        else blacklist.revokeGroup(groupId);
        assertFalse(filter.isAuth(request(token)));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        String unrelated = provider.createToken("other-user", List.of(Access.JAHADI), new ObjectId(), new ObjectId());
        assertTrue(filter.isAuth(request(unrelated)));
    }

    @Test
    void detachedMemberCanSignInAgainWithoutTheBlacklistedGroup() {
        blacklist.revokeGroup(groupId);
        String fresh = provider.createToken("synthetic-user", List.of(Access.JAHADI), null, userId);
        assertTrue(filter.isAuth(request(fresh)));
    }

    @Test
    void tokensIssuedBeforeJtiWasAddedCanStillAuthenticateAndBeRevoked() {
        String legacy = Jwts.builder().setSubject("synthetic-user")
                .claim("id", userId.toHexString()).claim("groupId", groupId.toHexString())
                .claim("roles", List.of(java.util.Map.of("authority", "JAHADI")))
                .setIssuedAt(new Date()).setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(SignatureAlgorithm.HS256, KEY).compact();
        assertTrue(filter.isAuth(request(legacy)));
        provider.removeTokenFromCache(legacy);
        assertFalse(filter.isAuth(request(legacy)));
    }
}
