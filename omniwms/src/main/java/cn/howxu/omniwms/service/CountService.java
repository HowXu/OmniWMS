package cn.howxu.omniwms.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.mapper.CountMapper;

@Service
public class CountService {

    private final CountMapper mapper;

    public CountService(CountMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public long create(long warehouseId, long locationId, long skuId, Integer countedQty, String reason) {
        if (warehouseId <= 0 || locationId <= 0 || skuId <= 0 || countedQty == null || countedQty < 0 || reason == null
                || reason.isBlank() || reason.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的参数");
        }

        mapper.insertHeader(reason);
        long id = mapper.insertedId();
        if (mapper.insertLine(id, warehouseId, locationId, skuId, countedQty) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该位置没有此SKU的余额记录");
        }
        return id;
    }

    @Transactional 
    public void post(long id) {
        // 确定状态
        if (mapper.markPosted(id) == 0) {
            if (!mapper.exists(id))
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "盘点单不存在");
            return;
        }
        int delta = mapper.delta(id);
        if (delta != 0 && mapper.adjust(id, delta) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "盘亏后在库量低于预占量");
        }

        if (mapper.appendMovement(id, delta) != 1) {
            throw new IllegalStateException("盘点流水写入失败");
        }

    }

}
