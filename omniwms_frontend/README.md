# OmniWMS 仓储作业台

Vue 3 + TypeScript + Arco

## 本地使用

在仓库根目录，已有凭据和业务数据时：

```sh
OUTBOX_ENABLED=true ORDER_EVENTS_ENABLED=true docker compose --profile events --profile search up -d --build gateway inventory fulfillment operation search frontend
```

打开 http://127.0.0.1:5173 。演示用户 `worker-a` 属于仓 3，`worker-b` 属于仓 2。开发机的随机密码位于 `~/.local/share/omniwms-dev/auth/accounts.env`。

在本目录执行 `pnpm install --frozen-lockfile && pnpm dev`。Vite 默认代理到宿主机 `127.0.0.1:8080`，静态部署时需要由 Web 服务器提供等效的同源反向代理。

- **库存台账**：按仓 / 库位 / SKU 查询。演示位置为 3 / 3 / 2。拒绝访问、记录不存在和实际余额为零分别显示。
- **订单工作台**：支持下单、按订单号刷新、按作业单上的任务号领取和扫码。
- **事件时间线**：必选仓，可按订单、本地起止时间和异常描述检索。

## 验证

本目录运行 `pnpm test:unit --run` 和 `pnpm build`。真实浏览器场景在仓库根目录运行：

```sh
uv run --no-project --with playwright python -m playwright install chromium --only-shell
uv run --no-project --with playwright python scenarios/ui-smoke.py ship
uv run --no-project --with playwright python scenarios/ui-smoke.py events <上一步输出的订单号>
```
