package cn.howxu.omniwms.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import cn.howxu.omniwms.mapper.ReservationMapper;
import cn.howxu.omniwms.model.Reservation;

@Service
public class ReservationService {
    private final ReservationMapper mapper;

    public ReservationService(ReservationMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public Reservation reserve(Reservation.Request req) {
        if (req.orderId() <= 0 || req.warehouseId() <= 0 || req.locationId() <= 0 || req.skuId() <= 0
                || req.quantity() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效参数");
        }

        try {
            mapper.claim(req);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仓 库位或SKU无效");
        }

        Reservation row = mapper.lockOrder(req.orderId());
        if (row.warehouseId() != req.warehouseId() || row.locationId() != req.locationId() || row.skuId() != req.skuId()
                || row.quantity() != req.quantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "同一订单不能更换预占参数");
        }
        if (!row.status().equals("PENDING")) {
            return row;
        }

        boolean reserved = mapper.reserve(req) == 1;
        if (reserved) {
            mapper.appendMovement(row);
        }
        // 提交失败记录
        mapper.finish(row.id(), reserved ? "RESERVED" : "INSUFFICIENT");
        return mapper.find(req.orderId());
    }

    public Reservation find(long orderId) {
        Reservation row = mapper.find(orderId);
        if (row == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "没有该订单的预占记录");
        return row;
    }
}
