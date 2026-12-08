package cn.howxu.omniwms.search.controller;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.search.service.EventIndex;

@RestController
public class EventSearchController {
    private final EventIndex index;

    public EventSearchController(EventIndex index) {
        this.index = index;
    }

    @GetMapping("/api/events")

    public EventIndex.Timeline find(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam long warehouseId,
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String q) {
        var allowed = jwt.getClaimAsStringList("warehouses");
        if (warehouseId <= 0 || allowed == null || !allowed.contains(Long.toString(warehouseId)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);

        if ((orderId != null && orderId <= 0)
                || (from != null && to != null && !from.isBefore(to)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);

        try {
            return index.search(warehouseId, orderId, from, to, q);
        } catch (RestClientException unavailable) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "事件索引不可用",
                    unavailable);
        }
    }
}
