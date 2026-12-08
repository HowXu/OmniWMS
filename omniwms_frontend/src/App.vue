<script setup lang="ts">
import { ref } from 'vue'
import { IconApps, IconFile, IconHistory, IconExport } from '@arco-design/web-vue/es/icon'
import { session, signIn, logout, authNotice, explain } from './api/wms'
import StockLedger from './views/StockLedger.vue'
import OrderWorkbench from './views/OrderWorkbench.vue'
import EventTimeline from './views/EventTimeline.vue'
import './workbench.css'

const pages = [
  { name: '库存台账', icon: IconApps, component: StockLedger },
  { name: '订单工作台', icon: IconFile, component: OrderWorkbench },
  { name: '事件时间线', icon: IconHistory, component: EventTimeline },
]
const page = ref(0),
  username = ref(''),
  password = ref(''),
  error = ref(''),
  busy = ref(false)
async function login() {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    await signIn(username.value.trim(), password.value)
    password.value = ''
    page.value = 0
  } catch (e) {
    error.value = explain(e)
  } finally {
    busy.value = false
  }
}
function leave() {
  logout()
  error.value = ''
  authNotice.value = ''
  page.value = 0
}
</script>

<template>
  <div v-if="!session" class="login-shell">
    <header class="brand"><span class="stamp">W</span> OmniWMS</header>
    <main class="login-card">
      <h1>登录工作台</h1>
      <p class="muted">使用仓库账号继续。可见数据与操作范围由账号授权决定。</p>
      <form @submit.prevent="login">
        <label
          >账号<input
            v-model="username"
            name="username"
            autocomplete="username"
            required
            placeholder="仓库员工账号"
        /></label>
        <label
          >密码<input
            v-model="password"
            name="password"
            type="password"
            autocomplete="current-password"
            required
        /></label>
        <p v-if="error || authNotice" class="notice" role="alert">{{ error || authNotice }}</p>
        <a-button type="primary" html-type="submit" :loading="busy" long>登录</a-button>
      </form>
      <div class="login-foot">
        <span>OMNI / WMS</span><span class="barcode" aria-hidden="true"></span>
      </div>
    </main>
  </div>
  <div v-else class="shell">
    <header class="topbar">
      <div class="brand"><span class="stamp">W</span> OmniWMS <small>仓储作业台</small></div>
      <div class="account">
        <span class="signal"></span>{{ session.username
        }}<button data-test="logout" @click="leave"><icon-export /> 退出</button>
      </div>
    </header>
    <aside>
      <div class="nav-caption">导航</div>
      <nav aria-label="导航">
        <button
          v-for="(item, i) in pages"
          :key="item.name"
          :class="{ current: page === i }"
          :aria-current="page === i ? 'page' : undefined"
          @click="page = i"
        >
          <component :is="item.icon" aria-hidden="true" /><span>{{ item.name }}</span>
        </button>
      </nav>
    </aside>
    <main class="workspace">
      <h1>{{ pages[page]?.name }}</h1>
      <KeepAlive><component :is="pages[page]?.component" /></KeepAlive>
    </main>
  </div>
</template>
