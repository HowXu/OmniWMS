<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { api, ApiError, explain, session, stateLabel, type Order, type Ticket } from '../api/wms'

type Kind = 'claim' | 'scan'
type Attempt = { key: string; state: 'retry' | 'done' }
const cache = 'omniwms.work.' + (session.value?.username ?? '')
const initial = () => ({
  warehouseId: '3',
  locationId: '3',
  skuId: '2',
  quantity: '1',
  orderId: '',
  taskId: '',
  barcode: '',
  place: null as Attempt | null,
  claim: null as Attempt | null,
  scan: null as Attempt | null,
})
const draft = reactive(initial())
try {
  Object.assign(draft, JSON.parse(sessionStorage.getItem(cache) || '{}'))
} catch {
  /* start clean */
}
watch(draft, () => sessionStorage.setItem(cache, JSON.stringify(draft)), { flush: 'sync' })
const busy = ref(''),
  order = ref<Order>(),
  orderMsg = ref(''),
  taskMsg = ref('')
const uncertain = computed(() => draft.claim?.state === 'retry' || draft.scan?.state === 'retry')
const validId = (s: string) => /^[1-9][0-9]*$/.test(s) && Number.isSafeInteger(Number(s))
const key = (): Attempt => ({ key: crypto.randomUUID(), state: 'retry' })
// Network errors and 5xx can happen after commit: retry the original intent and its key.
const definitive = (e: unknown) => e instanceof ApiError && [400, 403, 404, 409].includes(e.status)
async function place() {
  if (busy.value || draft.place?.state === 'done') return
  if (![draft.warehouseId, draft.locationId, draft.skuId, draft.quantity].every(validId)) {
    orderMsg.value = '请输入有效的正整数。'
    return
  }
  busy.value = 'place'
  orderMsg.value = ''
  order.value = undefined
  draft.place ??= key()
  try {
    const o = await api<Order>(
      '/orders',
      {
        warehouseId: Number(draft.warehouseId),
        locationId: Number(draft.locationId),
        skuId: Number(draft.skuId),
        quantity: Number(draft.quantity),
      },
      draft.place.key,
    )
    order.value = o
    draft.orderId = String(o.id)
    draft.place.state = 'done'
    orderMsg.value =
      o.status === 'PENDING'
        ? '订单已受理，预占待确认。请按原订单号刷新，不要重新下单。'
        : '订单已受理。'
  } catch (e) {
    orderMsg.value = explain(e)
    if (definitive(e)) draft.place = null
    else orderMsg.value += ' 请用原键重试。'
  } finally {
    busy.value = ''
  }
}
async function lookup() {
  if (busy.value) return
  if (!validId(draft.orderId)) {
    orderMsg.value = '请输入有效的订单号。'
    return
  }
  busy.value = 'lookup'
  orderMsg.value = ''
  order.value = undefined
  try {
    order.value = await api<Order>('/orders/' + draft.orderId)
  } catch (e) {
    orderMsg.value = explain(e)
  } finally {
    busy.value = ''
  }
}
function clearResult() {
  order.value = undefined
  orderMsg.value = ''
}
function nextOrder() {
  draft.place = null
  draft.orderId = ''
  clearResult()
}
function resetTask() {
  draft.claim = null
  draft.scan = null
  draft.taskId = ''
  draft.barcode = ''
  taskMsg.value = ''
}
async function act(kind: Kind) {
  if (busy.value || draft[kind]?.state === 'done') return
  if (!validId(draft.taskId) || (kind === 'scan' && !draft.barcode.trim())) {
    taskMsg.value = '请输入有效的作业任务号；扫码时还需要条码。'
    return
  }
  busy.value = kind
  draft[kind] ??= key()
  const attempt = draft[kind]!
  try {
    const t = await api<Ticket>(`/tasks/${draft.taskId}/${kind}`, {
      operationId: attempt.key,
      ...(kind === 'scan' ? { barcode: draft.barcode } : {}),
    })
    if (t.actionStatus === 'CONFIRMED') {
      attempt.state = 'done'
      draft.orderId = String(t.orderId)
      order.value = undefined
      orderMsg.value = ''
      taskMsg.value =
        (kind === 'claim' ? '领取已确认' : '扫码已确认') +
        ` · 订单 ${t.orderId} / 预占 ${t.reservationId}。可刷新订单核对状态。`
    } else {
      taskMsg.value = '动作待确认。重试会使用原操作号。'
    }
  } catch (e) {
    taskMsg.value = explain(e)
    if (definitive(e)) draft[kind] = null
    else taskMsg.value += ' 请重试原操作。'
  } finally {
    busy.value = ''
  }
}
</script>
<template>
  <p class="intro">创建出库订单，按作业单领取任务并复核条码。请求结果未知时使用原操作号重试。</p>
  <section class="panel">
    <h2><span>01</span> 下单与核对</h2>
    <form @submit.prevent="place">
      <fieldset class="fields" :disabled="!!busy || !!draft.place">
        <label
          >仓库 ID<input
            name="warehouseId"
            v-model="draft.warehouseId"
            required
            inputmode="numeric"
        /></label>
        <label
          >库位 ID<input name="locationId" v-model="draft.locationId" required inputmode="numeric"
        /></label>
        <label
          >SKU ID<input name="skuId" v-model="draft.skuId" required inputmode="numeric"
        /></label>
        <label
          >出库数量<input name="quantity" v-model="draft.quantity" required inputmode="numeric"
        /></label>
      </fieldset>
      <div class="buttons">
        <a-button
          type="primary"
          html-type="submit"
          :disabled="!!busy || draft.place?.state === 'done'"
          >{{ draft.place?.state === 'retry' ? '原键重试下单' : '提交订单' }}</a-button
        >
        <a-button v-if="draft.place?.state === 'done'" :disabled="!!busy" @click="nextOrder"
          >准备新订单</a-button
        >
      </div>
    </form>
    <form class="subrow" @submit.prevent="lookup">
      <label
        >订单号<input
          name="orderId"
          v-model="draft.orderId"
          :disabled="!!busy"
          @input="clearResult"
          required
          inputmode="numeric"
          placeholder="输入或使用刚创建的订单号" /></label
      ><a-button html-type="submit" :disabled="!!busy">刷新订单</a-button>
    </form>
    <p v-if="orderMsg" class="feedback" role="status">{{ orderMsg }}</p>
    <div v-if="order" class="record">
      <strong>#{{ order.id }} · {{ stateLabel[order.status] || order.status }}</strong
      ><code>{{ order.status }}</code>
      <p>
        仓 {{ order.warehouseId }} / 库位 {{ order.locationId }} / SKU {{ order.skuId }} · 数量
        {{ order.quantity }} · 预占 {{ order.reservationId ?? '—' }}
      </p>
    </div>
  </section>
  <section class="panel">
    <h2><span>02</span> 任务领取与扫码</h2>
    <p class="hint">使用作业单上的任务号，不是订单号或预占号。</p>
    <div class="fields">
      <label
        >作业任务号<input
          name="taskId"
          v-model="draft.taskId"
          :disabled="!!busy || !!draft.claim || !!draft.scan"
          inputmode="numeric"
          placeholder="任务 ID"
      /></label>
      <label
        >商品条码<input
          name="barcode"
          v-model="draft.barcode"
          :disabled="!!busy || !!draft.scan"
          placeholder="扫描或输入完整条码"
          @keyup.enter="!busy && !uncertain && act('scan')"
      /></label>
    </div>
    <div class="buttons">
      <a-button
        :disabled="!!busy || draft.claim?.state === 'done' || !!draft.scan"
        @click="act('claim')"
        >{{
          draft.claim?.state === 'retry' ? '原号重试领取' : draft.claim ? '已领取' : '领取任务'
        }}</a-button
      >
      <a-button
        data-test="scan"
        type="primary"
        :disabled="!!busy || draft.scan?.state === 'done' || draft.claim?.state === 'retry'"
        @click="act('scan')"
        >{{
          draft.scan?.state === 'retry' ? '原号重试扫码' : draft.scan ? '扫码已确认' : '确认扫码'
        }}</a-button
      >
      <a-button v-if="draft.claim || draft.scan" :disabled="!!busy || uncertain" @click="resetTask"
        >切换任务</a-button
      >
    </div>
    <p v-if="taskMsg" class="feedback" role="status">{{ taskMsg }}</p>
  </section>
</template>
