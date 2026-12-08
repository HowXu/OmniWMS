# OmniWMS 仓储作业台

这是一个本机可运行的 Java 仓储后端。用一笔出库单验证三件事：多人下单不会占到同一份库存；请求超时或消息重复不会扣两次货；搜索停机时仍能出库。Vue 工作台提供库存台账、订单作业和事件时间线；只读助手按订单号返回查证结果、记录 ID 和观测时间。

## 从空库启动

在仓库根目录执行。以下是 **Linux + Docker Compose v2/v5** 的演示路径：宿主需要 JDK 21、Bash、curl、Python 3.11+、uv、OpenSSL，能够拉取镜像和 Gradle 依赖。机上实测总内存约 15 GiB。前端和 Agent 在容器内运行，宿主不必先安装 Node 或 Python 项目依赖。

**只在全新环境初始化。** `.env` 是业务数据库凭据；仓库外的认证目录存放签名私钥和演示账号密码。已有库请沿用原文件，不能为旧数据卷重新生成密码。

```bash
python3 scenarios/prepare-demo-env.py
uv run --no-project --with bcrypt python scenarios/prepare-auth.py
```

在**同一个终端**启动服务并运行后面的脚本（新开终端要重新 `export`）：

```bash
export COMPOSE_FILE=compose.yaml:compose.demo.yaml COMPOSE_PROFILES=events,search
export OUTBOX_ENABLED=true ORDER_EVENTS_ENABLED=true
(cd omniwms && ./gradlew bootJar --max-workers=2)
docker compose up -d --build
```

演示覆盖文件用构建出的五个 bootJar 启动 Java 服务，不常驻五个 Gradle 编译进程。改了 Java 后需要重新构建 Jar、重新创建相应容器。开发时可只用 `compose.yaml` 跑 `bootRun`。默认不依赖 Redis；要复现 Redis 对照实验，见[原始报告](reports/reservation.md)。

等业务 API 就绪（`up -d` 返回不代表应用已能接受请求）：

```bash
(
  set -e
  for p in inventory:8080 fulfillment:8081 operation:8082 search:8083; do
    timeout 150 bash -c 'until docker compose exec -T "$1" curl -fsS -m 3 -o /dev/null "http://localhost:$2/actuator/health" 2>/dev/null; do sleep 2; done' _ "${p%:*}" "${p#*:}"
  done
  curl -fsS --retry 20 --retry-all-errors --retry-delay 1 -o /dev/null "${WMS_GATEWAY_URL:-http://127.0.0.1:8080}/.well-known/jwks.json"
  python3 scenarios/seed-demo.py
)
```

如果超时或种子报错，先查 `docker compose ps -a` 和对应服务日志，不要清库。种子可原样重跑，固定单号不会把消耗掉的货补回来。

打开 **http://127.0.0.1:5173**。`worker-a` 看仓 `3`，`worker-b` 看仓 `2`；密码只在本机认证目录的 `accounts.env`，默认目录是 `~/.local/share/omniwms-dev/auth/`。没有管理员账号。用 `worker-a` 查询 **仓 3 / 库位 3 / SKU 2**：刚完成空库播种时，在库 `57`、预占 `4`、可用 `53`。订单号和作业任务号请从本次种子输出取，不要假定相等。

**接着做什么：** [演示手册](scenarios/demo.md)包含出库、到期释放、越仓拒绝、停搜索与消息重放、浏览器及 Agent 验收。

## 请求如何落账

接口字段、权限、返回码及各类 ID 的用途见 [Gateway HTTP 契约](contracts/http.md)。

| 服务 | 职责 |
|---|---|
| Gateway | 对外 HTTP `127.0.0.1:8080`。登录签发 15 分钟 JWT，按方法和路径转发；业务服务还要检查实际仓号。 |
| Inventory（Gradle 根项目） | MySQL 维护余额、入库、盘点、预占与流水。预占增加 `reserved`，到期只释放 `reserved`，出库同时减少 `on_hand` 与 `reserved`。 |
| Fulfillment / Operation | 履约先提交本地订单，再请求预占；作业领取和扫码用操作号重试，后台恢复未知结果，网络调用不跨本地事务。 |
| Kafka / Search | 库存变更与 Outbox 同事务；收到 Kafka 确认后标记已发。消费者分别去重；ES 以 `eventId` 覆盖写入。时间线是投影，不是库存账本。 |
| Agent | 经 Gateway 使用当前员工令牌查订单、预占、事件。`events: []` 是没检索到，`events: null` 是证据暂不可用，不会把两者说成“没出库”。默认查证不依赖模型；另有可选的 DeepSeek 工具调用接口，用自然语言排查一张订单。见[演示手册](scenarios/demo.md#可选deepseek-排障)。 |

仅用于本机：业务 HTTP 不发布宿主端口，但内部库存写接口仍信任 Compose 网络，不是生产级服务间鉴权。单节点 Kafka/ES 不代表高可用。每单一个 SKU、一个库位、一次整行出库；没有商品目录管理、按订单反查任务的页面或通用管理后台。

## 测试与已有测量

```bash
(cd omniwms && ./gradlew test --max-workers=1)  # Testcontainers 需要 Docker
(cd omniwms_agent && uv run --frozen python -m pytest -q)
(cd omniwms_frontend && pnpm install --frozen-lockfile && pnpm test:unit --run && pnpm build)
```

前端本机测试环境为 Node 26 + pnpm 12，Agent 需要 Python ≥3.13（uv 管理）。资源有限时先停演示栈再跑 Java 测试。Java 中没有测试源的子模块不等于有单测覆盖，跨服务行为用演示手册复验。

[预占压测](reports/reservation.md)：100 个不同订单抢 10 件，六轮均为 10 笔成功、90 笔不足、零异常。关闭/开启 Redis 准入时，**各三轮 P95 的中位数**分别为 **762.33 / 269.62 ms**，热点余额 UPDATE 尝试数为 **100 / 19**。测的是单机库存接口，不是整条出库链路的生产吞吐。
