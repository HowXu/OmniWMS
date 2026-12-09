<p align="center"><img src="./screenshots/mark.png" width="76" height="72" alt="OmniWMS 仓储作业台标识"></p>
<h1 align="center">OmniWMS</h1>
<p align="center">面向前置仓的分布式即时履约系统</p>
<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-ED8B00">
  <img alt="Spring Boot 4" src="https://img.shields.io/badge/Spring_Boot-4-6DB33F?logo=springboot&logoColor=white">
  <img alt="MyBatis" src="https://img.shields.io/badge/MyBatis-B32025">
  <img alt="MySQL 8.4" src="https://img.shields.io/badge/MySQL-8.4-4479A1?logo=mysql&logoColor=white">
  <img alt="Redis 7.4" src="https://img.shields.io/badge/Redis-7.4-DC382D?logo=redis&logoColor=white">
  <img alt="Apache Kafka" src="https://img.shields.io/badge/Apache_Kafka-231F20?logo=apachekafka&logoColor=white">
  <img alt="Elasticsearch" src="https://img.shields.io/badge/Elasticsearch-005571?logo=elasticsearch&logoColor=white">
  <img alt="Docker Compose" src="https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white">
</p>

<table align="center">
  <tr>
    <td align="center"><a href="./screenshots/login.png"><img src="./screenshots/login.png" width="400" alt="仓库员工登录页"></a><br>员工登录</td>
    <td align="center"><a href="./screenshots/stock.png"><img src="./screenshots/stock.png" width="400" alt="按仓库、库位和 SKU 查询在库、预占和可用数量"></a><br>库存台账</td>
  </tr>
  <tr>
    <td align="center"><a href="./screenshots/orders.png"><img src="./screenshots/orders.png" width="400" alt="订单工作台查询已出库订单，并提供任务领取和扫码入口"></a><br>订单工作台</td>
    <td align="center"><a href="./screenshots/events.png"><img src="./screenshots/events.png" width="400" alt="同一张出库单的预占、拣货和出库记录"></a><br>事件时间线</td>
  </tr>
</table>

## OmniWMS

OmniWMS 是一个面向仓库作业人员的作业系统。货物入库或盘点后，库存服务按仓库、库位和 SKU 记账。员工在工作台提交出库单，系统预占库存，领取任务并扫描正确的商品条码后，才同时扣减在库量和预占量。未领取的预占在 15 分钟后到期，只释放占用，不减少实物库存。每张订单处理一个库位的一种商品。

如果扫码已经成功，但员工没收到回包，可以用原操作号重试，不会再扣一次货。库存流水和待发事件在同一个 MySQL 事务内提交，后台收到 Kafka 确认后才把事件标记为已发送。因此停掉搜索服务不影响出库。恢复后，时间线能补回这段记录。重复投递的事件按 `eventId` 写入同一篇 Elasticsearch 文档。

只读助手用当前员工的权限查订单。普通查证不需要模型。启用后端API后，可以问“这单为什么没发货？”。模型会按问题选择查订单、预占或事件，回答旁附上实际查到的记录。员工无权查看该单时，服务不会向模型发送问题。

## 技术栈

| 类别 | 组件 | 用途 |
| --- | --- | --- |
| 后端 | Java 21、Spring Boot 4、MyBatis、Flyway | 库存记账、订单履约、作业领取与复核，分别管理各服务的数据库迁移。 |
| 网关与权限 | Spring Cloud Gateway、Spring Security、JWT | 网关签发短期令牌，业务服务按实际订单或任务所属仓校验权限。 |
| 数据 | MySQL 8.4、Redis 7.4 | MySQL 裁决预占与释放，Redis Lua 减少热点余额更新，Redis 不可用时回到数据库。 |
| 消息与搜索 | Apache Kafka、Elasticsearch | 按订单号投递事件，履约、作业和搜索分别消费，支持按仓、订单、时间和异常描述检索。 |
| 前端 | Vue 3、TypeScript、Arco Design Vue、Vite | 提供库存台账、订单工作台和事件时间线，统一经网关访问后端。 |
| 助手 | Python、FastAPI、DeepSeek Tool Calling（可选） | 查询已授权订单，不提供写工具；事件服务不可用时仍可读取订单状态。 |
| 容器部署 | Docker、Docker Compose | 构建服务镜像，编排本地开发与演示环境，用命名卷保存数据。 |

**压测：** 本机用 100 个不同订单同时抢同一库位的 10 件货，六轮均为 10 笔预占成功、90 笔库存不足。关闭和开启 Redis 准入时，各三轮 HTTP P95 的中位数分别为 **762.33 ms** 和 **269.62 ms**，热点余额 UPDATE 尝试从 100 次降到 19 次。可用 [k6 压测脚本](./scenarios/k6/run-local.sh) 在隔离的 `inventory_bench` 库复测。

## 运行和构建

### Docker Compose

宿主机需要 Linux、Docker Engine 与 Compose、JDK 21、Python 3.11+、uv、OpenSSL、Bash 和 curl。全套演示在约 15 GiB 内存的机器上。前端和 Agent 在容器内启动，宿主不必先安装 Node.js 或模型 SDK。

**仅在全新环境初始化凭据**，已有数据卷请保留配套的 `.env` 和认证目录。

```bash
python3 scenarios/prepare-demo-env.py
uv run --no-project --with bcrypt python scenarios/prepare-auth.py
```

在同一个终端启动演示栈。

```bash
export COMPOSE_FILE=compose.yaml:compose.demo.yaml COMPOSE_PROFILES=events,search
export OUTBOX_ENABLED=true ORDER_EVENTS_ENABLED=true
(cd omniwms && ./gradlew bootJar --max-workers=2)
docker compose up -d --build
```

容器启动后，等待业务接口就绪，再导入示例库存和订单：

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

打开 **<http://127.0.0.1:5173>**。

以上数据中，`worker-a` 属于仓 `3`，`worker-b` 属于仓 `2`。随机密码在本机 `~/.local/share/omniwms-dev/auth/accounts.env`。

想实际扫一单，可以选种子输出中的 `A-PICK`：在订单工作台填它的**任务号**和条码，确认扫码，再用它的**订单号**刷新。

```bash
docker compose ps -a                       # 查看启动状态
docker compose logs --tail=50 inventory    # 检查库存服务
docker compose down                        # 停止并保留数据卷
```

### 本地开发与测试

开发前端时可只在容器里运行后端，用 Node.js 26、pnpm 12 在宿主启动 Vite。它默认把 `/api` 代理到 `http://127.0.0.1:8080`。

```bash
(cd omniwms_frontend && pnpm install --frozen-lockfile && pnpm dev)
```

从仓库根目录分别构建和测试。Java 集成测试使用 Testcontainers，需要能访问 Docker。Agent 测试使用 Python 3.13+。

```bash
(cd omniwms && ./gradlew test bootJar --max-workers=1)
(cd omniwms_frontend && pnpm install --frozen-lockfile && pnpm test:unit --run && pnpm build)
(cd omniwms_agent && uv run --frozen python -m pytest -q)
```

## 项目结构

```text
OmniWMS/
├── omniwms/               # Java / Gradle 工程
│   ├── src/               # 库存服务：入库、盘点、预占、流水与 Outbox
│   └── services/          # gateway、fulfillment、operation、search
├── omniwms_frontend/      # Vue 仓储作业台
├── omniwms_agent/         # FastAPI 只读工具、模型接口和测试
├── scenarios/             # 凭据初始化、示例数据、浏览器验收和故障重放脚本
├── screenshots/           # 演示界面截图
├── compose.yaml           # 本地开发服务、网络和数据卷
├── compose.demo.yaml      # 使用 bootJar 的演示配置
└── compose.deepseek.yaml  # 可选的模型密钥挂载
```

[演示手册](./scenarios/demo.md)给出了过期释放、跨仓拒绝、停搜索后出库以及重放同一条消息的操作步骤。

## 其它信息

License: [Apache License 2.0](./LICENSE)
Author: [dev@howxu.cn](mailto:dev@howxu.cn)
