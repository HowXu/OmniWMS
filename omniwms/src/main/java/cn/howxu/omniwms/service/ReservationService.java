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
    private final RedisAdmission redis;

    public ReservationService(ReservationMapper mapper, RedisAdmission redis) {
        this.mapper = mapper;
        this.redis = redis;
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
        // redis接入
        boolean tryUpdate = redis.mayHaveStock(req, () -> mapper.available(req))
                || mapper.available(req) >= req.quantity();

        boolean reserved = tryUpdate && mapper.reserve(req) == 1;
        if (reserved)
            mapper.appendMovement(row);
        // 先finish再deadlin
        mapper.finish(row.id(), reserved ? "RESERVED" : "INSUFFICIENT");

        if (reserved && redis.enabled()) {
            long deadline = mapper.deadline(req.orderId());
            redis.indexAfterCommit(req.orderId(), deadline);
        }
        return mapper.find(req.orderId());
    }

    @Transactional
    public Reservation pick(long orderId) {
        Reservation row = mapper.lockOrder(orderId);
        if (row == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "预占不存在");
        }

        if (row.status().equals("PICKING")) {
            return row; // 同一单重复领取 不重复改变状态
        }

        if (mapper.pick(orderId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "未预占或已过领取截止时间");
        }

        // 领取成功就改状态
        redis.indexAfterCommit(orderId, null);
        return mapper.find(orderId);
    }

    public Reservation find(long orderId) {
        Reservation row = mapper.find(orderId);
        if (row == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "没有该订单的预占记录");
        return row;
    }

    @Transactional
    public void expire(long orderId) {
        Reservation row = mapper.lockOrder(orderId);
        if (row == null || !row.status().equals("RESERVED")) {
            // ZSet可能晚一点点 这里只清理旧的提醒
            redis.indexAfterCommit(orderId, null);
            return;
        }

        if (mapper.expire(orderId) == 0) {
            return; // 依然为RESERVED但是MYSQL时间还没到期
        }

        // 成功把RESERVED改成EXPIRED事务可以释放余额
        if (mapper.release(row) != 1) {
            throw new IllegalStateException("预占余额与单据不一致");
        }
        mapper.appendRelease(row);
        redis.indexAfterCommit(orderId, null);
    }
}
