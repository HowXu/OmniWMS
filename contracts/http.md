# Gateway HTTP 契约

默认入口 `http://127.0.0.1:8080`。请求体为 JSON。除登录、公钥外，须发送 `Authorization: Bearer <当前员工令牌>`；不要发送密码或令牌给模型。查询取决于该员工可访问的仓，创建订单、领取和扫码还需要 `WORKER` 角色。

| 方法 / 路径 | 输入与结果 |
|---|---|
| POST `/api/auth/login` | `username, password` → `accessToken, tokenType, expiresIn`（秒）。错误凭据返回 401。 |
| GET `/.well-known/jwks.json` | 签名公钥，用于验证 JWT，不含私钥。 |
| GET `/api/stock` | 查询参数 `warehouseId, locationId, skuId` → `onHand, reserved, available`。授权内未建账的库位/SKU 组合是 404，不是三个零。 |
| POST `/api/orders` | 请求头 `Idempotency-Key`；请求体 `warehouseId, locationId, skuId, quantity`。已知业务结果 200（含库存不足）；预占结果未确定为 202，返回已持久化的订单号。原键同参可重放，改参数 409。 |
| GET `/api/orders/{id}` | 按已存订单的仓授权，返回单行订单及状态、可空的 `reservationId`。 |
| GET `/api/reservations/by-order/{orderId}` | 返回实际预占行，包含预占 `id`、`orderId`、`warehouseId`、`status`、`expiresAt`。查询用订单号，不是预占号。 |
| POST `/api/tasks/{id}/claim`、`/scan` | 使用**任务号**。领取体为 `operationId`，扫码再加 `barcode`；操作者来自 JWT。确认 200、待确认 202、冲突 409。丢回包时重用原操作号和参数。 |
| GET `/api/events` | 必填 `warehouseId`；可选 `orderId, q, from, to`。时间为带时区的 ISO 时间，区间左闭右开。同一过滤下返回 `events`（最多 100）、`total`、`exceptionCounts`。搜索服务本身可达但 ES 不可用时返回 503。 |
| POST `/api/assistant/ask` | 只收正整数 `orderId`。返回 `conclusion, orderId, reservation, events, eventNote, observedAt`。可缺预占或事件证据；不允许自报仓权限、身份、工具地址或写操作。 |
| POST `/api/assistant/diagnose` | 可选 DeepSeek 排障。请求体为 `orderId, question`（正整数、1–300 字非空问题）。先用调用者 JWT 读取订单；通过后才请求模型。返回 `orderId, orderStatus, answer, toolsUsed, evidence, observedAt`；证据与模型生成文本分开。只向模型发送问题和所选工具的精简证据。未配置密钥或模型不可用返回 503；无效模型工具调用返回 502，不执行它。 |

401 表示无有效身份，403 表示已登录但不允许，404 表示找不到记录；均不能展示为库存零或空时间线。入库、盘点、内部预占/拣货/出库接口**不是 Gateway 的开放路由**。集成脚本从容器内部准备入库数据，不应复制为员工客户端调用方式。

**追一笔出库：** 从订单号查订单和预占；Kafka 消息键为订单号，`aggregateId` 是预占号，`eventId` 是单个事件的稳定标识。正常路径的三条事件为 `ReservationCreated → PickingStarted → StockShipped`，未领取而过期是 `ReservationCreated → ReservationExpired`。Kafka 允许重复，ES 以事件 ID 写同一文档；事件无命中不是“未发生”的证据。
