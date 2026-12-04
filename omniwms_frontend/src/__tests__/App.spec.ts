import { describe, it, expect } from 'vitest'

import { mount } from '@vue/test-utils'
import App from '../App.vue'
import ArcoVue from '@arco-design/web-vue'

describe('App', () => {
  it('显示库存工作台', (_) => {
    const wrapper = mount(App, {
      global: {
        plugins: [ArcoVue],
      },
    })
    expect(wrapper.get('button').text()).toBe('库存工作台')
  })
})
