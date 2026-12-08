# 本地出库演示

先按 [README](../README.md) 启动并播种。以下命令从仓库根目录运行，沿用相同的 Compose 项目、配置文件、profiles 和凭据。不要用 `bash -x` 运行认证脚本，不要把 `.env`、`accounts.env`、令牌或私钥贴进日志。

## 1. 看一次成功、一笔过期和一个越仓拒绝

`python3 scenarios/seed-demo.py` 输出仓号、**订单号**、**任务号**和条码。`A-SENT` 等是种子标签，不是实际 ID。脚本保留四张订单：

| 种子标签 | 账号 | 在哪看，怎么操作 |
|---|---|---|
| `A-SENT` | `worker-a` | 已出库。在事件时间线填仓 `3` 和该订单号，得到 `ReservationCreated → PickingStarted → StockShipped`。 |
| `A-PICK` | `worker-a` | 已领取。在订单工作台填该**任务号**，扫码 `D41-1796525326766`，随后用该**订单号**刷新，可见已出库。 |
| `B-SENT` | `worker-b` | 在仓 `2` 查看一张标签纸出库单；`worker-a` 不能查看这张单。 |
| `B-READY` | `worker-b` | 留作过期单：不要领取。库存用 MySQL 时间裁决，创建约 15 分钟后加上补扫、投影延迟，订单应转为 `EXPIRED`。仓 `2` / 库位 `2` / 配送袋 SKU 的在库不变，预占减少 `2`，可用增加 `2`。 |

过期的是**未领取的预占**，不是已拣货的作业。若已经用 `B-READY` 出库，不要靠重跑种子或改开发库时间来“重置任务”；用 `worker-b` 在页面新建一张库存充足的订单，不领取，使用新号。若要用 `worker-a` 演示过期，同理在仓 `3` 下单，等待到期后按订单号查证。

把下面的 `A_ID`、`B_ID` 替换为实际的 `A-SENT` 订单号和仓 2 已过期订单号：

```bash
WMS_SHIPPED_ORDER_ID=A_ID bash scenarios/auth-scope.sh
WMS_SHIPPED_ORDER_ID=A_ID bash scenarios/order-scope.sh
python3 scenarios/assistant-scope.py A_ID B_ID
```

这三条只读，不会自行等待完整的 15 分钟。Agent 验收会分别用两个账号请求 `POST /api/assistant/ask`，请求体为 `{"orderId": 数值}`，身份**只**来自 `Authorization: Bearer …`。检查本仓记录和事件 ID、带时区的 `observedAt`，以及跨仓 `403`、无令牌 `401`、不存在 `404`。`observedAt` 是查证时间；出库时间看事件的 `occurredAt`。

要演示从下单开始的幂等处理，可运行 `bash scenarios/place-scope.sh`。它会新增入库单和履约单；相同 `Idempotency-Key` 同参返回同单，改数量返回 `409`，领取并扫码后只有一笔出库流水。`bash scenarios/task-scope.sh` 单测作业边界：它走内部库存造一笔预占，再经 Gateway 重复领取、扫码；保留作业与流水，**不创建履约订单**。

### 可选：DeepSeek 排障

原接口 `/api/assistant/ask` 不调用模型。自然语言入口是 `POST /api/assistant/diagnose`。本机已有给 Agent 单独准备的密钥文件时，从仓库根目录运行：

```bash
# 只给 Agent 挂载密钥。新机器需先以 0600 权限保存只含 API key 的文件，
# 默认 ~/.local/share/omniwms-dev/auth/deepseek.key，也可指定 WMS_DEEPSEEK_KEY_FILE。
export COMPOSE_FILE="${COMPOSE_FILE:-compose.yaml}:compose.deepseek.yaml"
docker compose up -d --no-deps agent
python3 scenarios/diagnose.py worker-a A_ID '现在订单是什么状态？'
python3 scenarios/diagnose.py worker-b B_ID '为什么没发货？请按预占和时间线说明依据。'
```

用真实订单号替换 `A_ID` 和 `B_ID`。从旧版本升级时，Gateway 也需用新路由构建并重启；按 README 全新启动则已包含。默认模型 `deepseek-flash`，模型服务固定为官方 HTTPS 地址；可以用 `DEEPSEEK_MODEL` 指定该账号支持工具调用的模型。每次成功排障消耗两次模型请求：第一次选工具，第二次根据证据组织回答。返回值的 `toolsUsed` 是实际选择，`evidence` 是服务端记录，不是模型生成的引用。

只有通过仓权限检查后才向 DeepSeek 发送问题；工具证据只包含订单号/状态、预占号/截止时间或事件 ID/类型/时间，不发送员工令牌、密码、密钥或原始事件描述。不要把敏感内容写进问题。模型不能选择订单、仓、URL 或执行写操作；模型不可用时仍可使用旧接口。前端暂未增加聊天入口。

## 2. 验证“搜索停了仍能出库”

```bash
bash scenarios/replay-search.sh
```

在本机专用演示栈上单独运行，避免其他人同时更改同一 SKU 的余额。脚本先确认搜索可查，再停 **Search 消费者**（不停止 Kafka 和 ES），新增一件入库并通过 Gateway 下单、领取、出库。此时订单 `SHIPPED`、任务 `DONE`、出库流水一条，ES 中该单为零条，Agent 仍返回出库结论但 `events: null`。恢复 Search 后索引补上三条事件。最后重发**原来的**出库事件：ES 文档版本增加，事件数仍是三条，出库流水仍是一条。

脚本通过容器内部接口造入库单，用只读 SQL 核对任务号和流水；浏览器和作业请求没有绕开 Gateway。脚本恢复消费者，若进程被强制杀死可用 `docker compose start search` 手动恢复。新增订单保留用于回看。

## 3. 可选：真实浏览器验收

```bash
uv run --no-project --with playwright python -m playwright install chromium --only-shell
uv run --no-project --with playwright python scenarios/ui-smoke.py ship
uv run --no-project --with playwright python scenarios/ui-smoke.py events 实际订单号
```

`ship` 新增一件货和一张订单，在浏览器登录、下单、领取和扫码；它只为模拟纸质作业单从作业库读任务号。`events` 查上一条输出的订单号，不写数据。如果刚出库而消费尚未追上，稍后再查。Linux 的 Chromium 还需要对应系统运行库。

## 4. 本次空库验收记录

用当前工作树（含待提交源码，不复制 `.env`、构建产物或业务数据）在独立目录重新构建；使用新认证目录、Compose 项目名及空卷，复用了这台机器的依赖和镜像缓存。首次种子的四张订单是 `1` 到 `4`；浏览器另建订单 `9`，用任务 `7` 出库，说明任务号不能用订单号代替。

- 停搜索期间，订单 `5` 已出库，ES 文档为 `0`；恢复后出现 `3` 条。重投同一出库事件后，文档版本 `1 → 2`，事件仍为 `3` 条、出库流水仍为 `1` 条。
- 过期验收只在一次性库把仓 3、仓 2 两张未领取预占的截止时间移到过去，不直接改状态、余额或事件。调度器释放的 `(在库变化, 预占变化)` 分别是 `(0, -1)` 和 `(0, -2)`；履约和 Agent 观测到 `EXPIRED`。这是验证真实过期处理，不是一次完整等待 15 分钟的计时实验。
- Java 12 项（库存 10、履约 2）、Agent 22 项、前端 4 项通过；前端类型检查、生产构建和真实 Chromium 的出库/时间线场景通过。测试结束后只移除本次隔离栈及其卷。

## 5. 保留数据、并行验收和清理

- `docker compose stop` 只停服务；`docker compose down` 删除本项目容器和网络，保留命名卷。**`down -v` 会删除本项目的 MySQL、Kafka、ES 和缓存卷**，不要在日常开发项目上执行。停服不是过期测试的计时器：恢复后补扫仍按数据库实际时间判断。
- 如果要在同一台机器并行起第二套，使用**另一份干净源码目录**，在初始化前设置以下环境。端口号可换成未占用的值；不要让脚本访问第一套的 Gateway，也不要复制第一套的 `.env`、认证目录或数据卷：

  ```bash
  export COMPOSE_PROJECT_NAME=wmsreview
  export WMS_AUTH_DIR="$HOME/.local/share/wmsreview/auth"
  export WMS_GATEWAY_PORT=18080 WMS_FRONTEND_PORT=15173 WMS_MYSQL_PORT=13306
  export WMS_GATEWAY_URL=http://127.0.0.1:18080 WMS_UI_URL=http://127.0.0.1:15173
  ```

  再按 README 生成**新**凭据、构建并启动。宿主脚本用上述回环地址，容器仍走 `gateway:8080`；浏览器打开 `$WMS_UI_URL`。预先检查同名项目/卷不存在，内存不足时不要并行跑两套。
- 演示数据涉及四个业务/认证库和消息、搜索状态。不要只回滚其中一库、修改 Flyway 历史，或拿开发卷跑 `reset-demo.sql`；该 SQL 专属 k6 的 `inventory_bench`。
