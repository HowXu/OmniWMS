package cn.howxu.omniwms.service;

import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import cn.howxu.omniwms.model.Reservation;

@Component
public class RedisAdmission {
    private static final Logger log = LoggerFactory.getLogger(RedisAdmission.class);
    private static final String DUE = "wms:reservation:due";

    private final DefaultRedisScript<Long> script = new DefaultRedisScript<>();
    private final StringRedisTemplate redis;
    private final boolean enabled;

    public RedisAdmission(StringRedisTemplate redis, @Value("${admission.enabled:false}") boolean enabled) {
        this.redis = redis;
        this.enabled = enabled;
        script.setLocation(new ClassPathResource("lua/admit.lua"));
        script.setResultType(Long.class);
    }

    public boolean mayHaveStock(Reservation.Request r, IntSupplier readAvailable) {
        if (!enabled)
            return true;

        String key = "wms:admit:{" + r.warehouseId() + ":" + r.locationId() + ":" + r.skuId() + "}";
        var keys = List.of(key, key + ":order:" + r.orderId());
        String qty = Integer.toString(r.quantity());

        Long answer;
        try {
            // keys是参数 qty和空字符串对应ARGV的1和2
            answer = redis.execute(script, keys, qty, "");
        } catch (DataAccessException e) {
            return true; // redis失败就放行到mysql
        }

        if (Long.valueOf(-1).equals(answer)) {
            // Lua表示缓存未初始化时 执行Mysql查询
            int seed = readAvailable.getAsInt();
            try {
                answer = redis.execute(script, keys, qty, Integer.toString(seed));
            } catch (DataAccessException e) {
                return true;
            }

        }
        return !Long.valueOf(0).equals(answer);
    }

    public boolean enabled() {
        return enabled;
    }

    public Set<String> due(long dbNow) {
        if (!enabled)
            return Set.of();
        try {
            // score是截止事件 member是订单id 每批最多为50
            return redis.opsForZSet().rangeByScore(DUE, 0, dbNow, 0, 50);
        } catch (DataAccessException offline) {
            return Set.of();
        }
    }

    // 从库存服务的@Transaction方法调用
    public void indexAfterCommit(long orderId, Long deadline) {
        if (!enabled)
            return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    String member = Long.toString(orderId);
                    if (deadline == null) {
                        redis.opsForZSet().remove(DUE, member);

                    } else {
                        redis.opsForZSet().add(DUE, member, deadline);

                    }
                } catch (DataAccessException e) {
                    log.debug("无法更新Redis到期索引 保留数据库结果: orderId={}", orderId);
                }
            }
        });
    }

}
