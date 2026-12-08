package cn.howxu.omniwms.gateway.controller;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;

@RestController
public class AuthController {

    private final JdbcClient db;
    private final JwtEncoder encoder;
    private final RSAKey key;
    private final BCryptPasswordEncoder password = new BCryptPasswordEncoder();
    private final String dummyHash = password.encode("unused-dummy-password");

    public AuthController(RSAKey key, JwtEncoder encoder, JdbcClient db) {
        this.db = db;
        this.encoder = encoder;
        this.key = key;
    }

    public record Login(String username, String password) {

    }

    record User(long id, String hash, String role) {
    }

    public record Token(String accessToken, String tokenType, int expiresIn) {
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return new JWKSet(key.toPublicJWK()).toJSONObject();
    }

    @PostMapping("/api/auth/login")
    public ResponseEntity<Token> login(@RequestBody Login req) {
        if (req.username() == null || req.password() == null
                || req.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        var user = db.sql("SELECT id, password_hash, role_code FROM app_user WHERE username = ?")
                .param(req.username)
                .query((r, i) -> new User(r.getLong(1), r.getString(2), r.getString(3)))
                .optional();
        if (!password.matches(req.password, user.map(User::hash).orElse(dummyHash)) || user.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        var u = user.get();
        var warehouses = db.sql("""
                   SELECT warehouse_id FROM user_warehouse
                   WHERE user_id=? ORDER BY warehouse_id
                """)
                .param(u.id())
                .query((r, i) -> Long.toString(r.getLong(1)))
                .list();

        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer("urn:omniwms:gateway")
                .subject(Long.toString(u.id()))
                .audience(List.of("omniwms-api"))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .claim("role", u.role)
                .claim("warehouses", warehouses)
                .build();

        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.getKeyID()).build();
        var token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Token(token, "Bearer", 900));
    }
}
