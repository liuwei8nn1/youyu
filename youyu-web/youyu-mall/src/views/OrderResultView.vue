<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { fetchOrder, payOrder } from '@/api/mall'
import { formatPrice, formatCountdown, parseDateTime } from '@/utils/format'
import { toast } from '@/utils/toast'
import PageHeader from '@/components/PageHeader.vue'

const route = useRoute()

const order = ref(null)
const loading = ref(true)
const error = ref('')
const paying = ref(false)
const payMessage = ref('')
const now = ref(Date.now())
let timer = null

const statusMap = {
  0: { text: '待支付', tone: 'pending' },
  1: { text: '已支付', tone: 'paid' },
  2: { text: '已发货', tone: 'paid' },
  3: { text: '已完成', tone: 'paid' },
  4: { text: '已取消', tone: 'cancelled' }
}

const status = computed(() => statusMap[order.value?.status] || { text: '未知', tone: 'pending' })

const expireAt = computed(() => parseDateTime(order.value?.payExpireTime))
const remainSeconds = computed(() => {
  if (!expireAt.value) return null
  return Math.max(0, Math.floor((expireAt.value.getTime() - now.value) / 1000))
})
const expired = computed(
  () => order.value?.status === 0 && remainSeconds.value !== null && remainSeconds.value <= 0
)
const countdown = computed(() => formatCountdown(remainSeconds.value || 0))
const canPay = computed(() => order.value?.status === 0 && !expired.value)

function formatTime(value) {
  const date = parseDateTime(value)
  if (!date) return ''
  const pad = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(
    date.getHours()
  )}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    order.value = await fetchOrder(route.params.id)
  } catch (e) {
    error.value = e.message || '订单加载失败'
  } finally {
    loading.value = false
  }
}

async function doPay() {
  if (!canPay.value) return
  paying.value = true
  payMessage.value = ''
  try {
    const result = await payOrder(order.value.id)
    if (result.success) {
      order.value.status = result.status
      order.value.payChannel = result.payChannel
      order.value.payNo = result.payNo
      order.value.payTime = result.payTime
      toast('支付成功')
    } else {
      payMessage.value = result.failureReason || '模拟支付失败，请稍后再试'
    }
  } catch (e) {
    payMessage.value = e.message || '支付失败'
    // 已取消 / 已超时：刷新订单拿到最终状态
    await load()
  } finally {
    paying.value = false
  }
}

onMounted(() => {
  load()
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})
</script>

<template>
  <div class="result">
    <PageHeader title="订单结果" kicker="ORDER" />

    <div v-if="loading" class="state-card">
      <p class="state-desc">加载中…</p>
    </div>

    <div v-else-if="error" class="state-card">
      <p class="state-title">订单加载失败</p>
      <p class="state-desc">{{ error }}</p>
      <button class="state-action" type="button" @click="load">重新加载</button>
    </div>

    <template v-else-if="order">
      <section class="status-card" :class="status.tone">
        <span class="status-text">{{ status.text }}</span>
        <template v-if="order.status === 0 && !expired">
          <p class="status-desc">
            请在 <b>{{ countdown.hours }}:{{ countdown.minutes }}:{{ countdown.seconds }}</b> 内完成支付
          </p>
        </template>
        <p v-else-if="expired" class="status-desc">订单已超过支付时限，等待系统自动取消</p>
        <p v-else-if="order.status === 1" class="status-desc">支付已完成</p>
        <p v-else-if="order.status === 4" class="status-desc">订单已取消，库存已回补</p>
      </section>

      <section class="card">
        <div class="goods">
          <h2>{{ order.productName }}</h2>
          <div class="goods-meta">
            <span>¥{{ formatPrice(order.productPrice) }} × {{ order.quantity }}</span>
            <b>¥{{ formatPrice(order.amount) }}</b>
          </div>
        </div>
        <div class="divider"></div>
        <dl class="meta">
          <div>
            <dt>订单号</dt>
            <dd>{{ order.orderNo }}</dd>
          </div>
          <div>
            <dt>下单时间</dt>
            <dd>{{ formatTime(order.createTime) }}</dd>
          </div>
          <div v-if="order.payChannel">
            <dt>支付渠道</dt>
            <dd>{{ order.payChannel }}</dd>
          </div>
          <div v-if="order.payNo">
            <dt>模拟流水号</dt>
            <dd>{{ order.payNo }}</dd>
          </div>
          <div v-if="order.payTime">
            <dt>支付时间</dt>
            <dd>{{ formatTime(order.payTime) }}</dd>
          </div>
        </dl>
      </section>

      <section class="card">
        <h3 class="card-title">收货信息</h3>
        <p class="receiver">{{ order.receiverName }} · {{ order.receiverPhone }}</p>
        <p class="address-text">
          {{ order.province }}{{ order.city }}{{ order.district }}{{ order.detailAddress }}
        </p>
      </section>

      <p v-if="payMessage" class="pay-message">{{ payMessage }}</p>

      <section class="actions">
        <button v-if="canPay" class="primary" type="button" :disabled="paying" @click="doPay">
          {{ paying ? '支付中…' : '立即支付（模拟）' }}
        </button>
        <p v-if="canPay" class="hint">模拟规则：订单号尾数为奇数支付成功，偶数支付失败。</p>
        <router-link to="/" class="back-home">返回首页 →</router-link>
      </section>
    </template>
  </div>
</template>

<style scoped>
.result {
  min-height: 100vh;
  padding-bottom: 40px;
}

.status-card {
  margin: 6px 18px 0;
  padding: 20px;
  border-radius: 20px;
  color: #fff5e7;
  background: linear-gradient(132deg, #ec7040, #c53f1d);
}

.status-card.paid {
  background: linear-gradient(132deg, #3f7a5f, #2f5d4a);
}

.status-card.cancelled {
  background: linear-gradient(132deg, #8b948c, #5c645e);
}

.status-text {
  font-family: var(--display);
  font-size: 24px;
  font-weight: 900;
  letter-spacing: 0.06em;
}

.status-desc {
  margin: 8px 0 0;
  font-size: 11.5px;
  line-height: 1.7;
  opacity: 0.92;
}

.status-desc b {
  font-family: var(--display);
  font-size: 15px;
  letter-spacing: 0.04em;
}

.card {
  margin: 14px 18px 0;
  padding: 16px 18px;
  border-radius: 18px;
  border: 1px solid var(--line);
  background: var(--card);
}

.goods h2 {
  margin: 0;
  font-size: 14px;
  font-weight: 800;
}

.goods-meta {
  margin-top: 8px;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  font-size: 11px;
  color: var(--muted);
}

.goods-meta b {
  font-family: var(--display);
  font-size: 19px;
  color: var(--tomato-deep);
}

.divider {
  height: 1px;
  margin: 14px 0;
  background: var(--line);
}

.meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.meta div {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.meta dt {
  flex: none;
  font-size: 10.5px;
  color: var(--muted);
}

.meta dd {
  margin: 0;
  font-size: 10.5px;
  color: var(--ink-soft);
  text-align: right;
  word-break: break-all;
}

.card-title {
  margin: 0 0 8px;
  font-size: 12px;
  font-weight: 800;
}

.receiver {
  margin: 0;
  font-size: 12px;
  font-weight: 700;
}

.address-text {
  margin: 5px 0 0;
  font-size: 11px;
  line-height: 1.7;
  color: var(--muted);
}

.pay-message {
  margin: 14px 20px 0;
  font-size: 11.5px;
  color: var(--tomato-deep);
}

.actions {
  padding: 20px 18px 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.primary {
  height: 46px;
  border-radius: 999px;
  background: linear-gradient(132deg, #ec7040, #c53f1d);
  color: #fff5e7;
  font-size: 13px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.primary:disabled {
  opacity: 0.6;
}

.hint {
  margin: 0;
  font-size: 10px;
  color: var(--muted);
  text-align: center;
}

.back-home {
  margin-top: 6px;
  text-align: center;
  font-size: 11.5px;
  color: var(--ink-soft);
  text-decoration: underline;
}
</style>
