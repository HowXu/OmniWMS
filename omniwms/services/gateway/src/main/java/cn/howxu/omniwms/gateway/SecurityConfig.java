package cn.howxu.omniwms.gateway;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

@Configuration
public class SecurityConfig {

    @Bean
    RSAKey signingKey(
            @Value("${wms.key:file:/run/secrets/wms_private.pem}") Resource file) throws Exception {
        try (var in = file.getInputStream()) {
            var key = (RSAPrivateCrtKey) RsaKeyConverters.pkcs8().convert(in);
            var spec = new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent());
            var pub = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(spec);

            return new RSAKey.Builder(pub).privateKey(key).keyID("local-v1").build();
        }
    }

    @Bean
    JwtEncoder encoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/.well-known/jwks.json").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/events", "/api/orders/{id}", "/api/stock",
                                "/api/reservations/by-order/{orderId}")
                        .authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/orders", "/api/tasks/{id}/claim",
                                "/api/tasks/{id}/scan")
                        .authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/tasks/{id}/claim", "/api/tasks/{id}/scan")
                        .authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(r -> r.jwt(Customizer.withDefaults())).build();
    }
}
