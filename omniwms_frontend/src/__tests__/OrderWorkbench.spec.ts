import { expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import ArcoVue from '@arco-design/web-vue'
import OrderWorkbench from '../views/OrderWorkbench.vue'

it('扫码丢回包后重试复用 operationId，成功后不重复提交，也不发送 actor', async () => {
  const call = vi
    .fn()
    .mockRejectedValueOnce(new TypeError('offline'))
    .mockResolvedValueOnce(
      Response.json({ orderId: 42, reservationId: 7, actionStatus: 'CONFIRMED' }),
    )
  vi.stubGlobal('fetch', call)
  const w = mount(OrderWorkbench, { global: { plugins: [ArcoVue] } })
  try {
    await w.get('[name=taskId]').setValue('9')
    await w.get('[name=barcode]').setValue('BOX42')
    await w.get('[data-test=scan]').trigger('click')
    await flushPromises()
    expect(w.text()).toContain('重试')
    await w.get('[data-test=scan]').trigger('click')
    await flushPromises()
    expect(call).toHaveBeenCalledTimes(2)
    expect(call.mock.calls[0]![0]).toBe('/api/tasks/9/scan')
    const first = JSON.parse(call.mock.calls[0]![1].body)
    expect(first.operationId).toBeTruthy()
    expect(first.barcode).toBe('BOX42')
    expect(first.actor).toBeUndefined()
    expect(JSON.parse(call.mock.calls[1]![1].body)).toEqual(first)
    expect(w.text()).toContain('扫码已确认')
    expect(w.get('[data-test=scan]').attributes('disabled')).toBeDefined()
  } finally {
    w.unmount()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  }
})
