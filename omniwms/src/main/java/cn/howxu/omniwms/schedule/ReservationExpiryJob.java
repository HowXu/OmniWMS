package cn.howxu.omniwms.schedule;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import cn.howxu.omniwms.mapper.ReservationMapper;
import cn.howxu.omniwms.service.RedisAdmission;
import cn.howxu.omniwms.service.ReservationService;

@Component
public class ReservationExpiryJob {
    private final ReservationService service;
    private final ReservationMapper mapper;
    private final RedisAdmission redis;

    public ReservationExpiryJob(ReservationService service, ReservationMapper mapper, RedisAdmission redis) {
        this.service = service;
        this.mapper = mapper;
        this.redis = redis;
    }

    // 快速检查 用数据库当前时间从Redis的ZSet里面取出已过期订单号
    @Scheduled(initialDelayString = "${expiry.fast-ms:2000}", fixedDelayString = "${expiry.fast-ms:2000}")
    public void sweepRedis() {
        if (!redis.enabled()) {
            return;
        }
        for (String orderId : redis.due(mapper.dbNow())) {
            service.expire(Long.parseLong(orderId));
        }
    }

    @Scheduled(initialDelayString = "${expiry.fallback-ms:10000}", fixedDelayString = "${expiry.fallback-ms:10000}")
    public void sweepDataBase() {
        for (long orderId : mapper.dueOrders()) {
            service.expire(orderId);
        }
    }
}
