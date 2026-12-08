<script setup lang="ts">
import { reactive, ref } from 'vue'
import { api, explain, timeLabel, type Timeline } from '../api/wms'
const form = reactive({ warehouseId: '3', orderId: '', from: '', to: '', q: '' })
const titles: Record<string, string> = {
  ReservationCreated: '库存已预占',
  PickingStarted: '开始拣货',
  StockShipped: '库存已出库',
  ReservationExpired: '预占已过期',
}
const result = ref<Timeline>(),
  busy = ref(false),
  error = ref(''),
  source = ref('')
async function query() {
  if (busy.value) return
  result.value = undefined
  error.value = ''
  if (form.from && form.to && form.from >= form.to) {
    error.value = '开始时间必须早于结束时间。'
    return
  }
  const q = new URLSearchParams({ warehouseId: form.warehouseId })
  if (form.orderId) q.set('orderId', form.orderId)
  if (form.q.trim()) q.set('q', form.q.trim())
  for (const key of ['from', 'to'] as const)
    if (form[key]) q.set(key, new Date(form[key]).toISOString())
  busy.value = true
  try {
    result.value = await api<Timeline>('/events?' + q)
    source.value = `仓 ${form.warehouseId}${form.orderId ? ' / 订单 ' + form.orderId : ''}`
  } catch (e) {
    error.value = explain(e)
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <p class="intro">按发生时间查看事件记录。索引可能落后于订单当前状态。</p>
  <section class="panel">
    <h2><span>01</span> 检索条件</h2>
    <form @submit.prevent="query">
      <fieldset :disabled="busy" class="fields">
        <label
          >仓库 ID<input
            v-model="form.warehouseId"
            name="warehouseId"
            required
            inputmode="numeric"
            pattern="[1-9][0-9]*"
        /></label>
        <label
          >订单号（可选）<input
            v-model="form.orderId"
            name="orderId"
            inputmode="numeric"
            pattern="[1-9][0-9]*"
        /></label>
        <label>异常描述（可选）<input v-model="form.q" name="q" placeholder="描述关键词" /></label>
        <label>开始时间（本地）<input v-model="form.from" type="datetime-local" /></label>
        <label>结束时间（不含）<input v-model="form.to" type="datetime-local" /></label>
        <a-button type="primary" html-type="submit" :loading="busy">查询事件</a-button>
      </fieldset>
    </form>
  </section>
  <section class="panel" aria-live="polite">
    <h2><span>02</span> 事件记录</h2>
    <p v-if="error" role="alert" class="notice">{{ error }}</p>
    <template v-else-if="result"
      ><p class="context">
        {{ source }} · 共 {{ result.total }} 条，显示 {{ result.events.length }} 条
      </p>
      <p v-if="!result.events.length" class="empty">
        索引中暂无匹配事件。可核对筛选条件，或稍后再查。
      </p>
      <ol v-else class="timeline">
        <li v-for="e in result.events" :key="e.eventId">
          <time>{{ timeLabel(e.occurredAt) }}</time>
          <h3>
            {{ titles[e.eventType] || e.eventType }} <code>{{ e.eventType }}</code>
          </h3>
          <p>订单 {{ e.orderId }} · 预占 {{ e.aggregateId }} · 版本 {{ e.aggregateVersion }}</p>
          <small>{{ e.eventId }}</small>
          <p v-if="e.description">{{ e.description }}</p>
        </li>
      </ol>
    </template>
    <p v-else class="empty">
      {{ busy ? '正在检索事件…' : '等待查询 · 可指定订单号追踪一次出库。' }}
    </p>
  </section>
</template>
