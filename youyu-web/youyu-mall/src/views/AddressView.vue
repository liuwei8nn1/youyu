<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { fetchAddresses, addAddress, setDefaultAddress } from '@/api/mall'
import { toast } from '@/utils/toast'
import PageHeader from '@/components/PageHeader.vue'

const addresses = ref([])
const loading = ref(true)
const error = ref('')
const saving = ref(false)
const showForm = ref(false)

const form = reactive({
  receiverName: '',
  receiverPhone: '',
  province: '',
  city: '',
  district: '',
  detailAddress: '',
  label: '家'
})

const defaultAddress = computed(
  () => addresses.value.find((item) => Number(item.isDefault) === 1) || null
)

async function load() {
  loading.value = true
  error.value = ''
  try {
    addresses.value = await fetchAddresses()
    showForm.value = addresses.value.length === 0
  } catch (e) {
    error.value = e.message || '地址加载失败'
  } finally {
    loading.value = false
  }
}

async function makeDefault(item) {
  if (Number(item.isDefault) === 1) {
    return
  }
  try {
    await setDefaultAddress(item.id)
    toast('已设为默认地址')
    await load()
  } catch (e) {
    // 错误提示已由请求层统一处理
  }
}

async function submit() {
  const required = ['receiverName', 'receiverPhone', 'province', 'city', 'district', 'detailAddress']
  if (required.some((key) => !String(form[key]).trim())) {
    toast('请把收货信息填写完整')
    return
  }
  saving.value = true
  try {
    await addAddress({ ...form, isDefault: 1 })
    toast('地址已添加')
    Object.assign(form, {
      receiverName: '',
      receiverPhone: '',
      province: '',
      city: '',
      district: '',
      detailAddress: '',
      label: '家'
    })
    showForm.value = false
    await load()
  } catch (e) {
    // 错误提示已由请求层统一处理
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="address">
    <PageHeader title="收货地址" kicker="ADDRESS" />

    <div v-if="loading" class="state-card">
      <p class="state-desc">加载中…</p>
    </div>

    <div v-else-if="error" class="state-card">
      <p class="state-title">地址加载失败</p>
      <p class="state-desc">{{ error }}</p>
      <button class="state-action" type="button" @click="load">重新加载</button>
    </div>

    <template v-else>
      <section v-if="defaultAddress" class="default-card">
        <span class="badge">默认地址</span>
        <h2>{{ defaultAddress.receiverName }} · {{ defaultAddress.receiverPhone }}</h2>
        <p>
          {{ defaultAddress.province }}{{ defaultAddress.city }}{{ defaultAddress.district
          }}{{ defaultAddress.detailAddress }}
        </p>
        <span v-if="defaultAddress.label" class="label">{{ defaultAddress.label }}</span>
      </section>

      <section v-else class="state-card small">
        <p class="state-title">还没有默认收货地址</p>
        <p class="state-desc">请添加或设置默认地址，下单前可以切换本次收货地址。</p>
      </section>

      <section v-if="addresses.length" class="list">
        <article v-for="item in addresses" :key="item.id" class="row">
          <div class="row-main">
            <h3>{{ item.receiverName }} · {{ item.receiverPhone }}</h3>
            <p>{{ item.province }}{{ item.city }}{{ item.district }}{{ item.detailAddress }}</p>
          </div>
          <button
            v-if="Number(item.isDefault) !== 1"
            class="ghost"
            type="button"
            @click="makeDefault(item)"
          >
            设为默认
          </button>
          <span v-else class="current">当前默认</span>
        </article>
      </section>

      <section class="actions">
        <button v-if="!showForm" class="primary" type="button" @click="showForm = true">
          新增收货地址
        </button>
      </section>

      <form v-if="showForm" class="form" @submit.prevent="submit">
        <h2 class="form-title">新增地址</h2>
        <label class="field">
          <span>收货人</span>
          <input v-model="form.receiverName" type="text" placeholder="请输入收货人姓名" />
        </label>
        <label class="field">
          <span>手机号</span>
          <input v-model="form.receiverPhone" type="tel" placeholder="11 位手机号" />
        </label>
        <div class="triple">
          <label class="field">
            <span>省份</span>
            <input v-model="form.province" type="text" placeholder="浙江省" />
          </label>
          <label class="field">
            <span>城市</span>
            <input v-model="form.city" type="text" placeholder="杭州市" />
          </label>
          <label class="field">
            <span>区县</span>
            <input v-model="form.district" type="text" placeholder="西湖区" />
          </label>
        </div>
        <label class="field">
          <span>详细地址</span>
          <input v-model="form.detailAddress" type="text" placeholder="街道、门牌号" />
        </label>
        <label class="field">
          <span>标签</span>
          <input v-model="form.label" type="text" placeholder="家 / 公司" />
        </label>
        <button class="primary" type="submit" :disabled="saving">
          {{ saving ? '保存中…' : '保存并设为默认' }}
        </button>
      </form>
    </template>
  </div>
</template>

<style scoped>
.address {
  min-height: 100vh;
  padding-bottom: 40px;
}

.default-card {
  margin: 6px 18px 0;
  padding: 18px;
  border-radius: 20px;
  background: linear-gradient(140deg, #fff6ec, #f6e5d4);
  border: 1px solid rgba(228, 87, 46, 0.18);
}

.badge {
  display: inline-block;
  padding: 3px 8px;
  border-radius: 999px;
  background: var(--tomato);
  color: #fff5e7;
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.default-card h2 {
  margin: 10px 0 6px;
  font-size: 14px;
  font-weight: 800;
}

.default-card p {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--ink-soft);
}

.default-card .label {
  display: inline-block;
  margin-top: 8px;
  font-size: 9.5px;
  color: var(--muted);
}

.list {
  margin: 18px 18px 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 16px;
  border: 1px solid var(--line);
  background: var(--card);
}

.row-main {
  flex: 1;
  min-width: 0;
}

.row-main h3 {
  margin: 0;
  font-size: 12.5px;
  font-weight: 700;
}

.row-main p {
  margin: 4px 0 0;
  font-size: 10.5px;
  color: var(--muted);
  line-height: 1.6;
}

.ghost {
  flex: none;
  padding: 6px 10px;
  border-radius: 999px;
  border: 1px solid var(--line);
  font-size: 10px;
  font-weight: 700;
  color: var(--tomato-deep);
}

.current {
  flex: none;
  font-size: 10px;
  color: var(--muted);
}

.actions {
  padding: 18px;
}

.primary {
  width: 100%;
  height: 44px;
  border-radius: 999px;
  background: var(--ink);
  color: #fff5e7;
  font-size: 12.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
}

.primary:disabled {
  opacity: 0.6;
}

.form {
  margin: 6px 18px 0;
  padding: 18px;
  border-radius: 20px;
  border: 1px solid var(--line);
  background: var(--card);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.form-title {
  margin: 0 0 2px;
  font-family: var(--display);
  font-size: 17px;
  font-weight: 900;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}

.field span {
  font-size: 10px;
  font-weight: 700;
  color: var(--ink-soft);
  letter-spacing: 0.06em;
}

.field input {
  height: 40px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--paper);
  font-size: 12.5px;
  outline: none;
}

.field input:focus {
  border-color: var(--tomato);
}

.triple {
  display: flex;
  gap: 8px;
}
</style>
