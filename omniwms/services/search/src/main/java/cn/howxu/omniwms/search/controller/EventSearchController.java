package cn.howxu.omniwms.search.controller;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.search.service.EventIndex;

@RestController
public class EventSearchController {
    private final EventIndex index;
    private final long demoWarehouse;

    public EventSearchController(@Value("${search.demo-warehouse-id}") long demoWarehouse, EventIndex index) {
        this.index = index;
        this.demoWarehouse = demoWarehouse;
    }

    @GetMapping("/api/events")
    public EventIndex.Timeline find(
            @RequestParam long warehouseId,
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String q) {
        if (warehouseId <= 0 || warehouseId != demoWarehouse)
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
