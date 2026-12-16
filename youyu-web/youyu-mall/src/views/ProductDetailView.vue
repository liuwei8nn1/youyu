<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchProductDetail, createOrder } from '@/api/mall'
import { auth } from '@/store/auth'
import { formatPrice } from '@/utils/format'
import PageHeader from '@/components/PageHeader.vue'
import AddressSelector from '@/components/AddressSelector.vue'
import { toast } from '@/utils/toast'

const route = useRoute()
const router = useRouter()

const product = ref(null)
const loading = ref(true)
const error = ref('')
const buying = ref(false)
const orderError = ref('')
const quantity = ref(1)
const addressId = ref('')

const palettes = [
  ['#f6d9c4', '#e8b48b'],
  ['#eee3c8', '#cdb884'],
  ['#f2cfc7', '#d99b89'],
  ['#dfe7d8', '#a7bf9e'],
  ['#f4e4bc', '#dcc078'],
  ['#e6dcea', '#b8a5c8']
]

const tone = computed(() => {
  const text = String(product.value?.id ?? '')
  let hash = 0
  for (let i = 0; i < text.length; i += 1) {
    hash = (hash * 31 + text.charCodeAt(i)) >>> 0
  }
  return palettes[hash % palettes.length]
})

const stock = computed(() => Number(product.value?.stock) || 0)
const soldOut = computed(() => stock.value <= 0)
const maxQuantity = computed(() => Math.max(1, Math.min(stock.value, 5)))

async function load() {
  loading.value = true
  error.value = ''
  try {
    product.value = await fetchProductDetail(route.params.id)
  } catch (e) {
    error.value = e.message || '商品加载失败'
  } finally {
    loading.value = false
  }
}

function changeQuantity(delta) {
  const next = quantity.value + delta
  quantity.value = Math.min(maxQuantity.value, Math.max(1, next))
}

async function buyNow() {
  if (soldOut.value) {
    return
  }
  if (!auth.isLogin()) {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  orderError.value = ''
  if (!addressId.value) {
    toast('请先配置并选择本次收货地址')
    return
  }
  buying.value = true
  try {
    const order = await createOrder({ productId: product.value.id, quantity: quantity.value, addressId: addressId.value })
    router.push(`/order/${order.id}`)
  } catch (e) {
    orderError.value = e.message || '下单失败'
  } finally {
    buying.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="detail">
    <PageHeader title="商品详情" kicker="GOODS" />

    <div v-if="loading" class="state-card">
      <p class="state-desc">加载中…</p>
    </div>

    <div v-else-if="error" class="state-card">
      <p class="state-title">商品加载失败</p>
      <p class="state-desc">{{ error }}</p>
      <button class="state-action" type="button" @click="load">重新加载</button>
    </div>

    <template v-else>
      <div
        class="hero-art"
        :style="{ background: `linear-gradient(145deg, ${tone[0]}, ${tone[1]})` }"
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
          <circle cx="32" cy="44" r="5" fill="none" stroke="rgba(27, 42, 35, 0.24)" stroke-width="2" />
        </svg>
      </div>

      <section class="info">
        <h1>{{ product.productName }}</h1>
        <p class="desc">{{ product.description || '集团精选 · 品质好物' }}</p>
        <div class="price-line">
          <b><small>¥</small>{{ formatPrice(product.price) }}</b>
          <span class="stock" :class="{ empty: soldOut }">
            {{ soldOut ? '已售罄' : `库存 ${stock} 件` }}
          </span>
        </div>
      </section>

      <button
        class="ask-ai"
        type="button"
        @click="router.push({ path: '/ai', query: { productId: product.id } })"
      >
        <span class="ask-ai-mark">AI</span>
        <span class="ask-ai-copy">
          <strong>问问 AI 购物助理</strong>
          <small>对这件商品有疑问？规格、用法、选购建议都可以问</small>
        </span>
        <span class="ask-ai-arrow">→</span>
      </button>

      <section class="qty">
        <span class="label">购买数量</span>
        <div class="stepper">
          <button type="button" :disabled="quantity <= 1" @click="changeQuantity(-1)">−</button>
          <span>{{ quantity }}</span>
          <button type="button" :disabled="quantity >= maxQuantity" @click="changeQuantity(1)">＋</button>
        </div>
      </section>

      <AddressSelector v-model="addressId" :disabled="buying" />
      <p v-if="orderError" class="order-error">{{ orderError }}</p>

      <div class="pay-bar">
        <div class="pay-total">
          <span>合计</span>
          <b><small>¥</small>{{ formatPrice(Number(product.price) * quantity) }}</b>
        </div>
        <button class="buy" type="button" :disabled="soldOut || buying" @click="buyNow">
          {{ soldOut ? '已售罄' : buying ? '下单中…' : '立即购买' }}
        </button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.detail {
  min-height: 100vh;
  padding-bottom: 110px;
}

.ask-ai {
  display: flex;
  align-items: center;
  gap: 10px;
  width: calc(100% - 40px);
  margin: 16px 20px 0;
  padding: 11px 14px;
  border-radius: 16px;
  border: 1px solid rgba(228, 87, 46, 0.2);
  background: linear-gradient(135deg, #fff7ea, #fce8d5);
  text-align: left;
}

.ask-ai-mark {
  flex: none;
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  border-radius: 11px;
  background: linear-gradient(135deg, #ec7040, #c53f1d);
  color: #fff5e7;
  font-family: var(--display);
  font-size: 12px;
  font-weight: 900;
}

.ask-ai-copy {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.ask-ai-copy strong {
  font-size: 12.5px;
  font-weight: 800;
  color: var(--ink);
}

.ask-ai-copy small {
  font-size: 10px;
  line-height: 1.4;
  color: var(--muted);
}

.ask-ai-arrow {
  color: var(--tomato-deep);
}

.hero-art {
  margin: 8px 18px 0;
  aspect-ratio: 1 / 0.72;
  display: grid;
  place-items: center;
  border-radius: 24px;
  overflow: hidden;
  position: relative;
}

.hero-art::after {
  content: "";
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.5) 0.7px, transparent 0.7px);
  background-size: 6px 6px;
  opacity: 0.35;
}

.hero-art svg {
  width: 46%;
  height: 46%;
  position: relative;
  z-index: 1;
  filter: drop-shadow(0 8px 14px rgba(27, 42, 35, 0.14));
}

.info {
  padding: 18px 20px 0;
}

.info h1 {
  margin: 0;
  font-family: var(--display);
  font-size: 24px;
  font-weight: 900;
  letter-spacing: 0.02em;
  line-height: 1.3;
}

.desc {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--muted);
}

.price-line {
  margin-top: 14px;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.price-line b {
  font-family: var(--display);
  font-size: 30px;
  font-weight: 900;
  color: var(--tomato-deep);
  letter-spacing: -0.02em;
}

.price-line small {
  font-size: 14px;
  margin-right: 2px;
}

.stock {
  font-size: 11px;
  color: var(--muted);
}

.stock.empty {
  color: var(--tomato);
}

.qty {
  margin: 18px 18px 0;
  padding: 14px 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-radius: 16px;
  border: 1px solid var(--line);
  background: var(--card);
}

.label {
  font-size: 12px;
  font-weight: 700;
  color: var(--ink-soft);
}

.stepper {
  display: flex;
  align-items: center;
  gap: 14px;
}

.stepper button {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 1px solid var(--line);
  background: var(--paper);
  font-size: 15px;
  color: var(--ink);
}

.stepper button:disabled {
  opacity: 0.4;
}

.stepper span {
  min-width: 20px;
  text-align: center;
  font-size: 14px;
  font-weight: 700;
}

.order-error {
  margin: 14px 20px 0;
  font-size: 11.5px;
  color: var(--tomato-deep);
}

.pay-bar {
  position: fixed;
  left: 50%;
  bottom: 0;
  transform: translateX(-50%);
  z-index: 40;
  width: 100%;
  max-width: var(--shell);
  padding: 12px 18px calc(12px + env(safe-area-inset-bottom, 0px));
  display: flex;
  align-items: center;
  gap: 14px;
  background: rgba(255, 252, 246, 0.94);
  backdrop-filter: blur(14px);
  border-top: 1px solid var(--line);
}

.pay-total {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.pay-total span {
  font-size: 9px;
  color: var(--muted);
  letter-spacing: 0.1em;
}

.pay-total b {
  font-family: var(--display);
  font-size: 22px;
  font-weight: 900;
  color: var(--tomato-deep);
}

.pay-total small {
  font-size: 12px;
  margin-right: 1px;
}

.buy {
  flex: 1;
  height: 46px;
  border-radius: 999px;
  background: linear-gradient(132deg, #ec7040, #c53f1d);
  color: #fff5e7;
  font-size: 13px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.buy:disabled {
  opacity: 0.55;
}
</style>
