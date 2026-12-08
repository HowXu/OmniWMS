package cn.howxu.omniwms;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.DispatcherType;

@Configuration
public class InventorySecurity {

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/stock", "/api/reservations/by-order/{orderId}")
                        .authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/receipts", "/api/receipts/{id}/post", "/api/counts",
                                "/api/counts/{id}/post", "/api/reservations", "/api/reservations/by-order/{id}/pick",
                                "/api/reservations/by-order/{id}/ship")
                        .permitAll().anyRequest().denyAll())
                .oauth2ResourceServer(r -> r.jwt(Customizer.withDefaults())).build();
    }

    public static void requireWarehouse(Jwt jwt, long warehouseId) {
        var allowed = jwt.getClaimAsStringList("warehouses");
        if (allowed == null || !allowed.contains(Long.toString(warehouseId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

}
