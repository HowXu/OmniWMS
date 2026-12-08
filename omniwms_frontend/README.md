# OmniWMS 仓储作业台

Vue 3 + TypeScript + Arco。浏览器只调用同源 `/api`；JWT 授权、可用库存和订单最终状态均由后端判断。

## 本地使用

在仓库根目录，已有凭据和业务数据时：

```sh
OUTBOX_ENABLED=true ORDER_EVENTS_ENABLED=true docker compose --profile events --profile search up -d --build gateway inventory fulfillment operation search frontend
```

打开 http://127.0.0.1:5173 。演示用户 `worker-a` 属于仓 3，`worker-b` 属于仓 2。开发机的随机密码在 `~/.local/share/omniwms-dev/auth/accounts.env`，不写入前端源码或 Vite 构建变量。

也可在本目录执行 `pnpm install --frozen-lockfile && pnpm dev`。Vite 默认代理到宿主机 `127.0.0.1:8080`；Compose 已将目标设为 `http://gateway:8080`。静态部署时需要由 Web 服务器提供等效的同源反向代理。

- **库存台账**：按仓 / 库位 / SKU 查询。演示位置为 3 / 3 / 2。拒绝访问、记录不存在和实际余额为零分别显示。
- **订单工作台**：支持下单、按订单号刷新、按作业单上的任务号领取和扫码。当前 API 不返回“订单对应的任务号”；任务号须从作业单取得，不能用订单号或预占号代替。请求超时后用原键重试；动作待确认时不要换操作号。页面只发送操作号和条码，不提交操作者身份。
- **事件时间线**：必选仓，可按订单、本地起止时间和异常描述检索。展示索引已观测到的记录；索引落后或不可用不代表库存业务未发生。

JWT 只存当前标签页的 sessionStorage，不保存密码。工作台在同一标签页按账号保留表单和操作号，以便刷新或重新登录后重试原请求。

## 验证

本目录运行 `pnpm test:unit --run` 和 `pnpm build`。真实浏览器场景在仓库根目录运行：

```sh
uv run --no-project --with playwright python -m playwright install chromium --only-shell
uv run --no-project --with playwright python scenarios/ui-smoke.py ship
uv run --no-project --with playwright python scenarios/ui-smoke.py events <上一步输出的订单号>
```

`ship` 专供已有演示数据的开发 Compose：先为演示 SKU 入库 1 件，再通过真实浏览器登录、下单、领取、扫码；测试脚本只为模拟作业单从作业库读任务号，不是页面功能。该命令留下订单和出库流水，不清库。`events` 只读。
