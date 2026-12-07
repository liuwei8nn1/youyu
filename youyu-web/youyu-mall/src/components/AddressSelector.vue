<script setup>
import { computed, ref, watch } from 'vue'
import { fetchAddresses } from '@/api/mall'
import { auth } from '@/store/auth'

const props = defineProps({
  modelValue: { type: String, default: '' },
  disabled: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])
const addresses = ref([])
const loading = ref(false)
const error = ref('')
const reload = ref(0)
const selected = computed(() => addresses.value.find(item => String(item.id) === props.modelValue))
const hasDefault = computed(() => addresses.value.some(item => Number(item.isDefault) === 1))

watch([() => auth.userId, reload], async ([userId], _, onCleanup) => {
  let active = true
  onCleanup(() => { active = false })
  emit('update:modelValue', '')
  addresses.value = []
  error.value = ''
  loading.value = !!userId
  if (!userId) return
  try {
    const list = await fetchAddresses()
    if (!active) return
    addresses.value = list
    const defaultAddress = list.find(item => Number(item.isDefault) === 1)
    emit('update:modelValue', defaultAddress ? String(defaultAddress.id) : '')
  } catch (e) {
    if (active) error.value = e.message || '地址加载失败'
  } finally {
    if (active) loading.value = false
  }
}, { immediate: true })
</script>

<template>
  <section v-if="auth.isLogin()" class="address-selector">
    <div class="heading">
      <b>收货地址</b>
      <router-link v-if="!disabled" to="/address">管理地址 →</router-link>
    </div>
    <p v-if="loading">正在加载收货地址…</p>
    <div v-else-if="error">
      <p>{{ error }}</p>
      <button type="button" @click="reload++">重新加载</button>
    </div>
    <template v-else>
      <p v-if="!addresses.length">还没有收货地址，请先添加并设置默认地址。</p>
      <template v-else>
        <p v-if="!hasDefault">还没有默认地址，请先配置默认地址，或选择本次收货地址。</p>
        <select
          :value="modelValue"
          :disabled="disabled"
          aria-label="选择本次收货地址"
          @change="emit('update:modelValue', $event.target.value)"
        >
          <option disabled value="">请选择本次收货地址</option>
          <option v-for="item in addresses" :key="item.id" :value="String(item.id)">
            {{ item.receiverName }} · {{ item.receiverPhone }}{{ Number(item.isDefault) === 1 ? '（默认）' : '' }}
          </option>
        </select>
        <p v-if="selected" class="full-address">
          {{ selected.province }}{{ selected.city }}{{ selected.district }}{{ selected.detailAddress }}
        </p>
      </template>
    </template>
  </section>
</template>

<style scoped>
.address-selector {
  margin: 18px 18px 0;
  padding: 14px 16px;
  border-radius: 16px;
  border: 1px solid var(--line);
  background: var(--card);
  font-size: 12px;
}
.heading { display: flex; justify-content: space-between; gap: 12px; }
a, button { color: var(--tomato-deep); }
p { margin: 10px 0 0; color: var(--muted); line-height: 1.7; }
select {
  width: 100%;
  margin-top: 12px;
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--paper);
  color: var(--ink);
  font: inherit;
}
.full-address { color: var(--ink-soft); }
</style>
