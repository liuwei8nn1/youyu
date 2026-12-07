<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchProducts, fetchSeckills, buySeckill, fetchOrder } from '@/api/mall'
import { auth } from '@/store/auth'
import { formatPrice, formatCountdown, parseDateTime } from '@/utils/format'
import { toast } from '@/utils/toast'
import PageHeader from '@/components/PageHeader.vue'
import AddressSelector from '@/components/AddressSelector.vue'

const route = useRoute()
const router = useRouter()

const products = ref([])
const activities = ref([])
const loading = ref(true)
const error = ref('')
const now = ref(Date.now())

const buyingId = ref('')
const queued = ref(null)
const queueError = ref('')
const addressId = ref('')

let clockTimer = null
let pollTimer = null
let pollCount = 0

const palettes = [
  ['#f6d9c4', '#e8b48b'],
  ['#eee3c8', '#cdb884'],
  ['#f2cfc7', '#d99b89'],
  ['#dfe7d8', '#a7bf9e'],
  ['#f4e4bc', '#dcc078'],
  ['#e6dcea', '#b8a5c8']
]

function toneOf(id) {
  const text = String(id ?? '')
  let hash = 0
  for (let i = 0; i < text.length; i += 1) {
    hash = (hash * 31 + text.charCodeAt(i)) >>> 0
  }
  return palettes[hash % palettes.length]
}

const productMap = computed(() => {
  const map = new Map()
  products.value.forEach((product) => map.set(String(product.id), product))
  return map
})

const items = computed(() =>
  activities.value
    .map((activity) => {
      const product = productMap.value.get(String(activity.productId))
      if (!product) return null
      const startAt = parseDateTime(activity.startTime)
      const endAt = parseDateTime(activity.endTime)
      const started = !!startAt && startAt.getTime() <= now.value
      const ended = !!endAt && endAt.getTime() <= now.value
      const stock = Number(activity.stock) || 0
      const remaining = Math.max(0, Number(activity.remainingStock) || 0)
      const soldPercent =
        stock > 0 ? Math.min(100, Math.max(0, ((stock - remaining) / stock) * 100)) : 100
      const countdown = started
        ? formatCountdown(((endAt?.getTime() ?? now.value) - now.value) / 1000)
        : formatCountdown(((startAt?.getTime() ?? now.value) - now.value) / 1000)
      return {
        ...activity,
        product,
        started,
        ended,
        remaining,
        soldPercent,
        countdown,
        tone: toneOf(activity.id)
      }
    })
    .filter(Boolean)
    .sort((a, b) => (a.started === b.started ? 0 : a.started ? -1 : 1))
)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [page, list] = await Promise.all([
      fetchProducts({ page: 1, pageSize: 60 }),
      fetchSeckills()
    ])
    products.value = page?.list ?? page?.records ?? []
    activities.value = Array.isArray(list) ? list : []
  } catch (e) {
    error.value = e.message || '秒杀活动加载失败'
  } finally {
    loading.value = false
  }
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function startPolling(orderId) {
  stopPolling()
  pollCount = 0
  queued.value = { orderId, message: '排队中，正在为你创建订单…' }
  queueError.value = ''

  pollTimer = setInterval(async () => {
    pollCount += 1
    try {
      const order = await fetchOrder(orderId, { silent: true })
      stopPolling()
      queued.value = null
      toast('抢购成功，正在生成订单')
      router.push(`/order/${order.id}`)
    } catch (e) {
      if (pollCount >= 20) {
        stopPolling()
        queued.value = null
        queueError.value = `订单 ${orderId} 仍在排队，可稍后重试或联系客服`
      }
    }
  }, 1500)
}

async function grab(item) {
  if (!auth.isLogin()) {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  if (!item.started || item.ended || item.remaining <= 0) {
    return
  }
  if (!addressId.value) {
    toast('请先配置并选择本次收货地址')
    return
  }
  buyingId.value = String(item.id)
  queueError.value = ''
  try {
    const result = await buySeckill({ productId: item.productId, quantity: 1, addressId: addressId.value })
    startPolling(result.orderId)
  } catch (e) {
    queueError.value = e.message || '抢购失败'
  } finally {
    buyingId.value = ''
  }
}

onMounted(() => {
  load()
  clockTimer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})

onUnmounted(() => {
  if (clockTimer) clearInterval(clockTimer)
  stopPolling()
})
</script>

<template>
  <div class="seckill">
    <PageHeader title="限时秒杀" kicker="FLASH DEAL" />

    <div v-if="loading" class="state-card">
      <p class="state-desc">加载中…</p>
    </div>

    <div v-else-if="error" class="state-card">
      <p class="state-title">秒杀活动加载失败</p>
      <p class="state-desc">{{ error }}</p>
      <button class="state-action" type="button" @click="load">重新加载</button>
    </div>

    <template v-else>
      <AddressSelector v-model="addressId" :disabled="!!buyingId || !!queued" />
      <div v-if="queued" class="queue-card">
        <span class="spinner"></span>
        <div>
          <p class="queue-title">{{ queued.message }}</p>
          <p class="queue-desc">订单号 {{ queued.orderId }}，请不要重复下单</p>
        </div>
      </div>

      <p v-if="queueError" class="queue-error">{{ queueError }}</p>

      <section v-if="items.length" class="list">
        <article v-for="item in items" :key="item.id" class="deal">
          <div
            class="thumb"
            :style="{ background: `linear-gradient(145deg, ${item.tone[0]}, ${item.tone[1]})` }"
          >
            <svg viewBox="0 0 64 64" aria-hidden="true">
              <path
                d="M24 9h16v5c0 2 2 3 4 5 4 3 6 7 6 12v15a8 8 0 0 1-8 8H22a8 8 0 0 1-8-8V31c0-5 2-9 6-12 2-2 4-3 4-5V9Z"
                fill="none"
                stroke="rgba(27, 42, 35, 0.42)"
                stroke-width="2.4"
                stroke-linejoin="round"
              />
              <path d="M18 34h28" stroke="rgba(27, 42, 35, 0.24)" stroke-width="2" />
            </svg>
            <span class="state" :class="{ soon: !item.started, over: item.ended }">
              {{ item.ended ? '已结束' : item.started ? '抢购中' : '即将开始' }}
            </span>
          </div>

          <div class="body">
            <h2>{{ item.product.productName }}</h2>
            <div class="price">
              <b><small>¥</small>{{ formatPrice(item.seckillPrice) }}</b>
              <s>¥{{ formatPrice(item.product.price) }}</s>
            </div>
            <div class="bar">
              <span :style="{ width: `${item.soldPercent}%` }"></span>
            </div>
            <div class="foot">
              <span>剩 {{ item.remaining }} 件 · {{ item.limitPerUser }} 件/人</span>
              <span class="countdown">
                {{ item.started ? '距结束' : '距开抢' }}
                {{ item.countdown.hours }}:{{ item.countdown.minutes }}:{{ item.countdown.seconds }}
              </span>
            </div>
            <button
              class="grab"
              type="button"
              :disabled="!item.started || item.ended || item.remaining <= 0 || !!queued || !!buyingId"
              @click="grab(item)"
            >
              {{
                item.ended
                  ? '活动已结束'
                  : !item.started
                    ? '未开始'
                    : item.remaining <= 0
                      ? '已抢光'
                      : buyingId === String(item.id)
                        ? '提交中…'
                        : '立即抢购'
              }}
            </button>
          </div>
        </article>
      </section>

      <div v-else class="state-card">
        <p class="state-title">本场秒杀正在筹备</p>
        <p class="state-desc">开始后会出现在这里，先去首页逛逛全部好物。</p>
      </div>
    </template>
  </div>
</template>

<style scoped>
.seckill {
  min-height: 100vh;
  padding-bottom: 30px;
}

.queue-card {
  margin: 8px 18px 0;
  padding: 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  border-radius: 16px;
  background: rgba(228, 87, 46, 0.1);
  border: 1px solid rgba(228, 87, 46, 0.24);
}

.spinner {
  width: 22px;
  height: 22px;
  flex: none;
  border-radius: 50%;
  border: 2.5px solid rgba(228, 87, 46, 0.2);
  border-top-color: var(--tomato);
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.queue-title {
  margin: 0;
  font-size: 12px;
  font-weight: 700;
}

.queue-desc {
  margin: 4px 0 0;
  font-size: 10px;
  color: var(--muted);
}

.queue-error {
  margin: 12px 20px 0;
  font-size: 11px;
  color: var(--tomato-deep);
}

.list {
  padding: 14px 18px 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.deal {
  display: flex;
  gap: 13px;
  padding: 12px;
  border-radius: 20px;
  border: 1px solid var(--line);
  background: var(--card);
}

.thumb {
  position: relative;
  width: 96px;
  flex: none;
  border-radius: 14px;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.thumb svg {
  width: 58%;
  height: 58%;
}

.state {
  position: absolute;
  top: 6px;
  left: 6px;
  padding: 2px 6px;
  border-radius: 999px;
  background: var(--tomato);
  color: #fff5e7;
  font-size: 8px;
  font-weight: 800;
}

.state.soon {
  background: rgba(27, 42, 35, 0.5);
}

.state.over {
  background: rgba(27, 42, 35, 0.35);
}

.body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.body h2 {
  margin: 0;
  font-size: 13px;
  font-weight: 800;
  line-height: 1.35;
}

.price {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.price b {
  font-family: var(--display);
  font-size: 21px;
  font-weight: 900;
  color: var(--tomato-deep);
}

.price small {
  font-size: 11px;
  margin-right: 1px;
}

.price s {
  font-size: 10px;
  color: var(--muted);
}

.bar {
  height: 4px;
  border-radius: 999px;
  background: rgba(27, 42, 35, 0.08);
  overflow: hidden;
}

.bar span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ec7040, #c53f1d);
}

.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 9px;
  color: var(--muted);
}

.countdown {
  white-space: nowrap;
}

.grab {
  margin-top: 2px;
  height: 34px;
  border-radius: 999px;
  background: var(--ink);
  color: #fff5e7;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 0.06em;
}

.grab:disabled {
  opacity: 0.45;
}
</style>
