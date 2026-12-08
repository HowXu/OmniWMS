import { afterEach, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import ArcoVue from '@arco-design/web-vue'
import App from '../App.vue'

afterEach(() => {
  vi.unstubAllGlobals()
  sessionStorage.clear()
})

it('登录后查余额；403 不保留上一仓结果，退出清空会话', async () => {
  const call = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ accessToken: 'demo', expiresIn: 900 }))
    .mockResolvedValueOnce(Response.json({ onHand: 18, reserved: 7, available: 11 }))
    .mockResolvedValueOnce(new Response(null, { status: 403 }))
  vi.stubGlobal('fetch', call)
  const w = mount(App, { global: { plugins: [ArcoVue] } })
  expect(w.text()).toContain('登录工作台')
  await w.get('input[name=username]').setValue('worker-a')
  await w.get('input[name=password]').setValue('private')
  await w.get('form').trigger('submit')
  await flushPromises()
  await w.get('form').trigger('submit')
  await flushPromises()
  expect(w.get('[data-test=available]').text()).toBe('11')
  expect(new Headers(call.mock.calls[1]![1].headers).get('Authorization')).toBe('Bearer demo')
  await w.get('input[name=warehouseId]').setValue('2')
  await w.get('form').trigger('submit')
  await flushPromises()
  expect(w.text()).toContain('无仓库权限')
  expect(w.find('[data-test=available]').exists()).toBe(false)
  await w.get('[data-test=logout]').trigger('click')
  expect(w.text()).toContain('登录工作台')
  expect(JSON.stringify(sessionStorage)).not.toContain('private')
  w.unmount()
})
