import { expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { Button } from '@arco-design/web-vue'
import EventTimeline from '../views/EventTimeline.vue'

it('索引不可用不冒充零结果；空结果只描述投影，查询带仓号和单号', async () => {
  const call = vi
    .fn()
    .mockResolvedValueOnce(new Response(null, { status: 503 }))
    .mockResolvedValueOnce(Response.json({ events: [], total: 0, exceptionCounts: {} }))
  vi.stubGlobal('fetch', call)
  const w = mount(EventTimeline, { global: { plugins: [Button] } })
  try {
    await w.get('[name=orderId]').setValue('6')
    await w.get('form').trigger('submit')
    await flushPromises()
    expect(w.get('[role=alert]').text()).toContain('服务暂不可用')
    expect(w.text()).not.toContain('共 0 条')
    await w.get('form').trigger('submit')
    await flushPromises()
    expect(call.mock.calls[1]![0]).toBe('/api/events?warehouseId=3&orderId=6')
    expect(w.text()).toContain('索引中暂无匹配事件')
  } finally {
    w.unmount()
    vi.unstubAllGlobals()
  }
})
