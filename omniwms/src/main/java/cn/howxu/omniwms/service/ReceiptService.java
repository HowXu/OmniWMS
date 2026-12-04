package cn.howxu.omniwms.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.mapper.ReceiptMapper;


@Service 
public class ReceiptService {
    private final ReceiptMapper mapper;

    public ReceiptService(ReceiptMapper mapper) {
        this.mapper = mapper;
    }

    // 封装orm 事务操作
    @Transactional
    public long create(String receiptNo, long warehouseId, long locationId, long skuId, int quantity) {
        if (receiptNo == null || receiptNo.isBlank() || receiptNo.length() > 64 || warehouseId <= 0 || locationId <= 0
                || skuId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "单号, 仓, 库位, SKU或者数量无效");
        }
        try {
            mapper.insertHeader(warehouseId, receiptNo);
            long id = mapper.insertedId();
            mapper.insertLine(id, warehouseId, locationId, skuId, quantity);
            return id;
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "同仓入库单号已存在", e);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效数据", e);
        }
    }

    @Transactional
    public void post(long id) {
        if (mapper.markPosted(id) == 0) {
            if (!mapper.exists(id))
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "入库单不存在");
            return;
        }

        if (mapper.addStock(id) == 0 || mapper.appendMovement(id) == 0) {
            throw new IllegalStateException("入库单没有可入账的明细");
        }
    }

    // 任一步骤异常都会触发回滚操作
}
