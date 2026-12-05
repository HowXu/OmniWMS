package cn.howxu.omniwms.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.service.CountService;

@RestController
@RequestMapping("/api/counts")
public class CountController {
    private final CountService service;

    public CountController(CountService service) {
        this.service = service;
    }

    public record CreateCount(long warehouseId, long locationId, long skuId, Integer countedQty, String reason) {
    }

    public record CreatedCount(long id) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedCount create(@RequestBody CreateCount data) {
        return new CreatedCount(
                service.create(data.warehouseId(), data.locationId(), data.skuId(), data.countedQty(), data.reason()));
    }

    @PostMapping("/{id}/post")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void post(@PathVariable("id") long id) {
        service.post(id);
    }
}
