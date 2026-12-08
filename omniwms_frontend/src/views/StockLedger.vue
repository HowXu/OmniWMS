<script setup lang="ts">
import { reactive, ref } from 'vue'
import { api, explain, type Stock } from '../api/wms'
const form = reactive({ warehouseId: '3', locationId: '3', skuId: '2' })
const result = ref<Stock>(),
  error = ref(''),
  busy = ref(false),
  source = ref('')
async function query() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  result.value = undefined
  try {
    result.value = await api<Stock>('/stock?' + new URLSearchParams(form))
    source.value = `仓 ${form.warehouseId} / 库位 ${form.locationId} / SKU ${form.skuId}`
  } catch (e) {
    error.value = explain(e)
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <p class="intro">按仓库、库位和 SKU 查询当前库存余额。</p>
  <section class="panel">
    <h2><span>01</span> 定位库存</h2>
    <form @submit.prevent="query">
      <fieldset :disabled="busy" class="fields">
        <label
          >仓库 ID<input
            v-model="form.warehouseId"
            name="warehouseId"
            inputmode="numeric"
            pattern="[1-9][0-9]*"
            required
        /></label>
        <label
          >库位 ID<input
            v-model="form.locationId"
            name="locationId"
            inputmode="numeric"
            pattern="[1-9][0-9]*"
            required
        /></label>
        <label
          >SKU ID<input
            v-model="form.skuId"
            name="skuId"
            inputmode="numeric"
            pattern="[1-9][0-9]*"
            required
        /></label>
        <a-button type="primary" html-type="submit" :loading="busy">查询余额</a-button>
      </fieldset>
    </form>
  </section>
  <section class="panel" aria-live="polite">
    <h2><span>02</span> 数量快照</h2>
    <p v-if="error" role="alert" class="notice">{{ error }}</p>
    <template v-else-if="result"
      ><p class="context">{{ source }}</p>
      <div class="metrics">
        <div>
          在库 <small>ON HAND</small><strong>{{ result.onHand }}</strong>
        </div>
        <div>
          预占 <small>RESERVED</small><strong>{{ result.reserved }}</strong>
        </div>
        <div class="active">
          可用 <small>AVAILABLE</small><strong data-test="available">{{ result.available }}</strong>
        </div>
      </div></template
    >
    <p v-else class="empty">
      {{ busy ? '正在读取库存余额…' : '等待查询 · 指定库位后显示在库、预占与可用数量。' }}
    </p>
  </section>
</template>
