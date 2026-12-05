# D3.4｜100 个不同订单抢一个库位的 10 件货

在本机隔离容器运行库存应用、MySQL 8.4、Redis 7.4 和 k6 1.0.0。直接请求库存的 `POST /api/reservations`，不经过履约服务。这是短时热点突发的对照，不是生产容量测算。

## 结果

| 轮次 | Redis 准入 | 成功 / 不足 / 异常 | HTTP P95 (ms) | 预占余额 UPDATE 尝试数 |
|---|---|---|---:|---:|
| 1 | 关 | 10 / 90 / 0 | 762.33 | 100 |
| 2 | 开 | 10 / 90 / 0 | 262.14 | 19 |
| 3 | 开 | 10 / 90 / 0 | 297.11 | 19 |
| 4 | 关 | 10 / 90 / 0 | 755.92 | 100 |
| 5 | 关 | 10 / 90 / 0 | 762.83 | 100 |
| 6 | 开 | 10 / 90 / 0 | 269.62 | 19 |

三轮 P95 的中位数：关 762.33 ms，开 269.62 ms（不是把所有请求合并后的 P95）。此样本中热点余额 UPDATE 尝试从 100 降至 19；两组实际占到货的始终是 10 笔。缓存只帮助减少对余额行的无效更新，不等于减少了 81% 的全部 SQL：每个请求仍需持久化订单预占结果，低余量提示还要用 MySQL 查询核实。

## 复现与口径

从项目根目录运行 `bash scenarios/k6/run-local.sh`。需 Docker、Gradle Wrapper 的运行环境和已有的开发库存 JDK 镜像 `ominiwms-inventory`（其他标签用 `INVENTORY_JDK_IMAGE` 指定）。脚本用当前源码构建 bootJar；隔离网络内建临时容器和专用库 `inventory_bench`，不连接、不重置开发库。退出时删除本次容器及其匿名卷。

- 每轮重新启动同一应用包（`-Xmx384m`），先用相同的 100 笔请求预热；再用 `scenarios/reset-demo.sql` 重置 A=10、B=5，清空临时 Redis。测量轮均从冷 Redis 提示键开始。
- `scenarios/k6/reserve.js` 使用 100 个虚拟用户，每人发一个不同订单，申请 A 仓同一库位的同一 SKU，各 1 件。仅 HTTP 200、订单号匹配且具有指定业务状态才计入成功或不足。
- HTTP P95 读取 k6 的 `http_req_duration`。MySQL 更新次数取 `performance_schema.events_statements_summary_by_digest.COUNT_STAR` 测量前后差，只匹配 `UPDATE stock_balance SET reserved = reserved + ...`，包括执行但未命中行的尝试。排除预热、重置、流水 INSERT 和订单状态更新。
- 每轮从 MySQL 验证 A 仓在库 10、预占 10；B 仓可用量仍为 5；预占记录 100 条、预占 +1 的流水 10 条。不计网络异常为库存不足。
- 本数据仅覆盖单机、单 SKU、库存很快售罄、每组 3 轮。不能外推到多 SKU、库存充足、持续流量或完整下单链路。
