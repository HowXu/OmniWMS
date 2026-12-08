import { expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { Button } from '@arco-design/web-vue'
import OrderWorkbench from '../views/OrderWorkbench.vue'

it('下单丢回包，重新打开工作台仍使用同键同参数；202 后改查原单', async () => {
  const order = {
    id: 32,
    warehouseId: 3,
    locationId: 3,
    skuId: 2,
    quantity: 1,
    status: 'PENDING',
    reservationId: null,
  }
  const call = vi
    .fn()
    .mockRejectedValueOnce(new TypeError('offline'))
    .mockResolvedValueOnce(Response.json(order, { status: 202 }))
    .mockResolvedValueOnce(Response.json({ ...order, status: 'RESERVED', reservationId: 21 }))
  vi.stubGlobal('fetch', call)
  const open = () => mount(OrderWorkbench, { global: { plugins: [Button] } })
  let w = open()
  try {
    await w.get('form').trigger('submit')
    await flushPromises()
    w.unmount()
    w = open()
    expect(w.text()).toContain('原键重试下单')
    await w.get('form').trigger('submit')
    await flushPromises()
    const headers = call.mock.calls
      .slice(0, 2)
      .map((c) => new Headers(c[1].headers).get('Idempotency-Key'))
    expect(headers[0]).toBeTruthy()
    expect(headers[1]).toBe(headers[0])
    expect(call.mock.calls[1]![1].body).toBe(call.mock.calls[0]![1].body)
    expect(w.get('input[name=orderId]').element).toHaveProperty('value', '32')
    expect(w.text()).toContain('预占待确认')
    await w.get('form.subrow').trigger('submit')
    await flushPromises()
    expect(call.mock.calls[2]![0]).toBe('/api/orders/32')
    expect(w.get('.record').text()).toContain('RESERVED')
  } finally {
    w.unmount()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  }
})
