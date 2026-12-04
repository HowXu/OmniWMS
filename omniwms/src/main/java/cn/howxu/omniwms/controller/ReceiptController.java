package cn.howxu.omniwms.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cn.howxu.omniwms.service.ReceiptService;

@RestController
@RequestMapping("/api/receipts")
public class ReceiptController {
    private final ReceiptService service;

    public ReceiptController(ReceiptService service) {
        this.service = service;
    }

    public record CreateReceipt(String receiptNo, long warehouseId, long locationId, long skuId, int quantity) {
    }

    public record CreatedReceipt(long id) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedReceipt create(@RequestBody CreateReceipt data) {
        return new CreatedReceipt(
                service.create(data.receiptNo(), data.warehouseId(), data.locationId(), data.skuId(), data.quantity()));
    }

    // 结果返回
    @PostMapping("/{id}/post")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void post(@PathVariable("id") long id) {
        service.post(id);
    }

}
