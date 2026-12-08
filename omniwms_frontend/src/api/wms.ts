import { ref } from 'vue'

type Session = { username: string; token: string; until: number }
const authKey = 'omniwms.session'
function restore(): Session | null {
  try {
    const s = JSON.parse(sessionStorage.getItem(authKey) || 'null')
    if (s?.token && s.until > Date.now()) return s
  } catch {
    /* Ignore an invalid local session. */
  }
  sessionStorage.removeItem(authKey)
  return null
}
export const session = ref(restore())
export const authNotice = ref('')
export function logout() {
  sessionStorage.removeItem(authKey)
  session.value = null
}
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message)
  }
}
const messages: Record<number, string> = {
  400: '参数无效，请检查输入。',
  401: '未登录或登录已过期。',
  403: '无仓库权限，或当前角色不能执行此操作。',
  404: '未找到对应记录。',
  409: '操作冲突，请核对条码、领取人和当前状态。',
  503: '服务暂不可用，请稍后重试。',
}
export async function api<T>(path: string, body?: unknown, key?: string): Promise<T> {
  const headers = new Headers()
  const login = path === '/auth/login'
  const token = session.value?.token
  if (!login && token) headers.set('Authorization', `Bearer ${token}`)
  if (body !== undefined) headers.set('Content-Type', 'application/json')
  if (key) headers.set('Idempotency-Key', key)
  const res = await fetch(`/api${path}`, {
    method: body === undefined ? 'GET' : 'POST',
    headers,
    signal: AbortSignal.timeout(15000),
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    if (res.status === 401 && !login && session.value?.token === token) {
      logout()
      authNotice.value = '登录已过期，请重新登录。'
    }
    throw new ApiError(
      res.status,
      login && res.status === 401
        ? '账号或密码不正确。'
        : messages[res.status] || `服务返回 ${res.status}，请稍后重试。`,
    )
  }
  return res.json()
}
export async function signIn(username: string, password: string) {
  const t = await api<{ accessToken: string; expiresIn: number }>('/auth/login', {
    username,
    password,
  })
  session.value = { username, token: t.accessToken, until: Date.now() + t.expiresIn * 1000 }
  sessionStorage.setItem(authKey, JSON.stringify(session.value))
  authNotice.value = ''
}
export const explain = (e: unknown) =>
  e instanceof ApiError ? e.message : '无法确认服务响应，请检查连接后重试。'
export type Stock = { onHand: number; reserved: number; available: number }
export type Order = {
  id: number
  warehouseId: number
  locationId: number
  skuId: number
  quantity: number
  status: string
  reservationId: number | null
}
export type Ticket = { orderId: number; reservationId: number; actionStatus: string }
export type StockEvent = {
  eventId: string
  eventType: string
  occurredAt: string
  orderId: number
  aggregateId: number
  aggregateVersion: number
  description?: string
}
export type Timeline = {
  events: StockEvent[]
  total: number
  exceptionCounts: Record<string, number>
}
export const timeLabel = (value: string) =>
  new Date(value).toLocaleString('zh-CN', { hour12: false })
export const stateLabel: Record<string, string> = {
  PENDING: '待确认',
  RESERVED: '已预占',
  PICKING: '拣货中',
  SHIPPED: '已出库',
  EXPIRED: '已过期',
  INSUFFICIENT: '库存不足',
  INVALID: '无效订单',
}
