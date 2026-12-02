package four.group.jahadi.Security;

import four.group.jahadi.Enums.Access;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static four.group.jahadi.Utility.StaticValues.TOKEN_EXPIRATION_MSEC;


@Component
public class JwtTokenProvider {

    @Autowired
    private MyUserDetails myUserDetails;

    @Autowired
    private JwtTokenBlacklist blacklist;

    public String createToken(String username, List<Access> roles, ObjectId groupId, ObjectId id) {
        Claims claims = Jwts.claims().setSubject(username);
        claims.put("roles", roles.stream().map(e -> new SimpleGrantedAuthority(e.getAuthority())).collect(Collectors.toList()));
        claims.put("groupId", groupId == null ? null : groupId.toString());
        claims.put("id", id.toString());

        Date now = new Date();
        Date validity = new Date(now.getTime() + TOKEN_EXPIRATION_MSEC);

        return Jwts.builder()
                .setClaims(claims)
                .setId(UUID.randomUUID().toString())
                .setIssuedAt(now)
                .setExpiration(validity)
                .signWith(SignatureAlgorithm.HS256, myUserDetails.getSharedKeyBytes())
                .compact();
    }

    public String createPatientToken(String identifier, ObjectId patientId) {
        Claims claims = Jwts.claims().setSubject(identifier);
        claims.put("id", patientId.toHexString());
        claims.put("groupId", null);
        claims.put("roles", List.of(new SimpleGrantedAuthority("PATIENT")));
        claims.put("patientToken", true);
        long now = blacklist.patientTokenIssuedAt(patientId);
        claims.put("issuedAtMillis", now);
        return Jwts.builder().setClaims(claims).setId(UUID.randomUUID().toString())
            .setIssuedAt(new Date(now)).setExpiration(new Date(now + 86400000L))
            .signWith(SignatureAlgorithm.HS256, myUserDetails.getSharedKeyBytes()).compact();
    }

    public void revokePatientTokens(ObjectId id) { blacklist.revokePatientTokens(id); }

    public Claims patientClaims(String token) {
        try {
            Claims claims = Jwts.parser().setSigningKey(myUserDetails.getSharedKeyBytes()).parseClaimsJws(token).getBody();
            if (!Boolean.TRUE.equals(claims.get("patientToken")) || blacklist.isRevoked(claims)) throw new IllegalArgumentException();
            return claims;
        } catch (Exception e) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "ورود مجدد لازم است");
        }
    }

    Authentication getAuthentication(String token) {
        UserDetails userDetails = myUserDetails.loadUserByUsername(token);
        return new UsernamePasswordAuthenticationToken(userDetails, "", userDetails.getAuthorities());
    }

    public String getUsername(String token) {
        return Jwts.parser().setSigningKey(myUserDetails.getSharedKeyBytes()).parseClaimsJws(token).getBody().getSubject();
    }

    public ObjectId getUserId(String token) {
        return new ObjectId(Jwts.parser().setSigningKey(myUserDetails.getSharedKeyBytes())
                .parseClaimsJws(token).getBody().get("id", String.class));
    }

    public String resolveToken(HttpServletRequest req) {
        String bearerToken = req.getHeader("Authorization");
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }

    public void removeTokenFromCache(String token) {
        Claims claims = Jwts.parser().setSigningKey(myUserDetails.getSharedKeyBytes())
                .parseClaimsJws(token).getBody();
        blacklist.revokeToken(claims);
    }

}
