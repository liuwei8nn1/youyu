<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchProducts, fetchSeckills } from '@/api/mall'
import { formatCountdown, formatPrice, parseDateTime } from '@/utils/format'
import ProductCard from '@/components/ProductCard.vue'

const router = useRouter()
const products = ref([])
const activities = ref([])
const keyword = ref('')
const activeKeyword = ref('')
const loading = ref(true)
const error = ref('')
const now = ref(Date.now())

let timer = null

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

const dealItems = computed(() =>
  activities.value
    .map((activity) => {
      const product = productMap.value.get(String(activity.productId))
      if (!product) {
        return null
      }
      const startAt = parseDateTime(activity.startTime)
      const endAt = parseDateTime(activity.endTime)
      if (!endAt || endAt.getTime() <= now.value) {
        return null
      }
      const stock = Number(activity.stock) || 0
      const remaining = Math.max(0, Number(activity.remainingStock) || 0)
      const soldPercent =
        stock > 0 ? Math.min(100, Math.max(0, ((stock - remaining) / stock) * 100)) : 100
      return {
        ...activity,
        product,
        startAt,
        endAt,
        stock,
        remaining,
        soldPercent,
        started: !!startAt && startAt.getTime() <= now.value,
        tone: toneOf(activity.id)
      }
    })
    .filter(Boolean)
    .sort((a, b) => (a.startAt?.getTime() ?? 0) - (b.startAt?.getTime() ?? 0))
)

const seckillByProduct = computed(() => {
  const map = new Map()
  dealItems.value.forEach((item) => map.set(String(item.productId), item))
  return map
})

const heroItem = computed(
  () =>
    dealItems.value.find((item) => item.started) ||
    dealItems.value[0] ||
    null
)

const heroCountdown = computed(() => {
  const item = heroItem.value
  if (!item) {
    return { hours: '00', minutes: '00', seconds: '00' }
  }
  const target =
    item.startAt && item.startAt.getTime() > now.value
      ? item.startAt.getTime()
      : item.endAt?.getTime()
  if (!target) {
    return { hours: '00', minutes: '00', seconds: '00' }
  }
  return formatCountdown((target - now.value) / 1000)
})

const heroCountdownLabel = computed(() => {
  const item = heroItem.value
  if (!item) {
    return ''
  }
  return item.started ? '距结束' : '距开抢'
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [page, seckills] = await Promise.all([
      fetchProducts({ page: 1, pageSize: 60, keyword: activeKeyword.value }),
      fetchSeckills()
    ])
    products.value = page?.list ?? page?.records ?? []
    activities.value = Array.isArray(seckills) ? seckills : []
  } catch (e) {
    error.value = e.message || '加载失败，请稍后再试'
    products.value = []
    activities.value = []
  } finally {
    loading.value = false
  }
}

function applySearch() {
  const value = keyword.value.trim()
  if (value === activeKeyword.value) {
    return
  }
  activeKeyword.value = value
  load()
}

function clearSearch() {
  keyword.value = ''
  if (activeKeyword.value) {
    activeKeyword.value = ''
    load()
  }
}

onMounted(() => {
  load()
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})

onUnmounted(() => {
  if (timer) {
    clearInterval(timer)
  }
})
</script>

<template>
  <div class="home">
    <header class="topbar">
      <div class="brand">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 2 3 7v10l9 5 9-5V7l-9-5Zm0 4.2 5.2 2.9L12 12l-5.2-2.9L12 6.2Z" />
        </svg>
        <span>集团商城</span>
      </div>

      <form class="search" @submit.prevent="applySearch">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="11" cy="11" r="7" />
          <path d="m20 20-3.2-3.2" />
        </svg>
        <input
          v-model="keyword"
          type="search"
          placeholder="搜索集团好物"
          enterkeyhint="search"
        />
        <button
          v-if="keyword"
          class="search-clear"
          type="button"
          aria-label="清空搜索"
          @click="clearSearch"
        >
          ×
        </button>
      </form>

      <button class="icon-btn" type="button" aria-label="AI 购物助理" @click="router.push('/ai')">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 3 14.2 9.8 21 12l-6.8 2.2L12 21l-2.2-6.8L3 12l6.8-2.2L12 3Z" />
        </svg>
        <span class="dot"></span>
      </button>
    </header>

    <button class="ai-banner" type="button" @click="router.push('/ai')">
      <span class="ai-mark">AI</span>
      <span class="ai-copy">
        <strong>AI 购物助理</strong>
        <small>商品怎么选、活动怎么参加，问我就好</small>
      </span>
      <span class="ai-arrow">→</span>
    </button>

    <template v-if="loading">
      <div class="loading-wrap">
        <div class="skeleton hero-skeleton"></div>
        <div class="skeleton-row">
          <div v-for="n in 3" :key="n" class="skeleton deal-skeleton"></div>
        </div>
        <div class="skeleton-grid">
          <div v-for="n in 4" :key="n" class="skeleton card-skeleton"></div>
        </div>
      </div>
    </template>

    <div v-else-if="error" class="error-wrap">
      <div class="state-card">
        <p class="state-title">没能连上商城</p>
        <p class="state-desc">{{ error }}</p>
        <button class="state-action" type="button" @click="load">重新加载</button>
      </div>
    </div>

    <template v-else>
      <section v-if="heroItem" class="hero-wrap">
        <article class="hero">
          <div class="hero-copy">
            <span class="eyebrow">
              <i class="live-dot"></i>
              {{ heroItem.started ? '限时秒杀 · 进行中' : '限时秒杀 · 即将开抢' }}
            </span>
            <h1 class="hero-product">{{ heroItem.product.productName }}</h1>
            <div class="hero-price">
              <b><small>¥</small>{{ formatPrice(heroItem.seckillPrice) }}</b>
              <s>¥{{ formatPrice(heroItem.product.price) }}</s>
            </div>
            <div class="hero-meta">
              <span>已抢 {{ Math.round(heroItem.soldPercent) }}%</span>
              <span class="hero-bar">
                <span
                  :style="{ width: `${heroItem.soldPercent}%` }"
                  class="hero-bar-fill"
                ></span>
              </span>
              <span>剩 {{ heroItem.remaining }} 件</span>
            </div>
            <div class="hero-actions">
              <button class="hero-cta" type="button" @click="router.push('/seckill')">
                立即抢购
                <span>→</span>
              </button>
              <span class="hero-countdown">
                {{ heroCountdownLabel }}
                <span>{{ heroCountdown.hours }}</span>:<span>{{ heroCountdown.minutes }}</span>:<span>{{ heroCountdown.seconds }}</span>
              </span>
            </div>
          </div>

          <div class="hero-art" aria-hidden="true">
            <span class="orb orb-1"></span>
            <span class="orb orb-2"></span>
            <svg class="hero-product-icon" viewBox="0 0 64 64">
              <path
                d="M24 9h16v5c0 2 2 3 4 5 4 3 6 7 6 12v15a8 8 0 0 1-8 8H22a8 8 0 0 1-8-8V31c0-5 2-9 6-12 2-2 4-3 4-5V9Z"
                fill="none"
                stroke="currentColor"
                stroke-width="2.4"
                stroke-linejoin="round"
              />
              <path d="M18 34h28" stroke="currentColor" stroke-width="2" opacity="0.6" />
              <circle cx="32" cy="44" r="5" fill="none" stroke="currentColor" stroke-width="2" />
            </svg>
            <span class="sticker">限时<small>秒杀</small></span>
            <span class="hero-num">01</span>
          </div>
        </article>
      </section>

      <section v-else class="section hero-empty">
        <div class="state-card">
          <p class="state-title">本场秒杀正在筹备</p>
          <p class="state-desc">先去下面逛逛全部好物，秒杀开始会出现在这里。</p>
        </div>
      </section>

      <section class="section">
        <div class="section-head">
          <div>
            <span class="section-kicker">FLASH DEAL</span>
            <h2>本场秒杀</h2>
          </div>
          <span class="count">共 {{ dealItems.length }} 件</span>
        </div>

        <div v-if="dealItems.length" class="deal-scroll">
          <article
            v-for="item in dealItems"
            :key="item.id"
            class="deal-card"
            @click="router.push(`/product/${item.productId}`)"
          >
            <div
              class="deal-thumb"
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
              <span class="deal-state" :class="{ soon: !item.started }">
                {{ item.started ? '抢购中' : '即将开始' }}
              </span>
            </div>
            <h3 class="deal-name">{{ item.product.productName }}</h3>
            <div class="deal-price">
              <b><small>¥</small>{{ formatPrice(item.seckillPrice) }}</b>
              <s>¥{{ formatPrice(item.product.price) }}</s>
            </div>
            <div class="deal-bar">
              <span :style="{ width: `${item.soldPercent}%` }"></span>
            </div>
            <div class="deal-foot">
              <span>剩 {{ item.remaining }} 件</span>
              <span>{{ item.limitPerUser }} 件/人</span>
            </div>
          </article>
        </div>

        <div v-else class="state-card small">
          <p class="state-desc">本场暂无秒杀商品，先看看全部好物。</p>
        </div>
      </section>

      <section class="section">
        <div class="section-head">
          <div>
            <span class="section-kicker">ALL GOODS</span>
            <h2>全部商品</h2>
          </div>
          <span class="count">{{ products.length }} 件</span>
        </div>

        <div v-if="products.length" class="product-grid">
          <router-link
            v-for="product in products"
            :key="product.id"
            :to="`/product/${product.id}`"
            class="product-link"
          >
            <ProductCard
              :product="product"
              :seckill="seckillByProduct.get(String(product.id))"
            />
          </router-link>
        </div>

        <div v-else class="state-card small">
          <p class="state-title">没有找到相关商品</p>
          <p class="state-desc">换个关键词试试，或清空搜索查看全部好物。</p>
        </div>
      </section>

      <footer class="home-footer">
        <span>YOUYU GROUP MALL</span>
        <span>集团精选 · 品质好物</span>
      </footer>
    </template>
  </div>
</template>

<style scoped>
.home {
  min-height: 100vh;
}

.ai-banner {
  display: flex;
  align-items: center;
  gap: 10px;
  width: calc(100% - 36px);
  margin: 4px 18px 0;
  padding: 11px 14px;
  border-radius: 16px;
  border: 1px solid rgba(228, 87, 46, 0.2);
  background: linear-gradient(135deg, #fff7ea, #fce8d5);
  text-align: left;
  box-shadow: 0 8px 18px rgba(27, 42, 35, 0.05);
}

.ai-mark {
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

.ai-copy {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.ai-copy strong {
  font-size: 12.5px;
  font-weight: 800;
  color: var(--ink);
}

.ai-copy small {
  font-size: 10px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ai-arrow {
  font-size: 14px;
  color: var(--tomato-deep);
}

/* ---------- 顶栏 ---------- */
.topbar {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: calc(env(safe-area-inset-top, 0px) + 12px) 18px 12px;
  background: linear-gradient(180deg, var(--paper) 74%, rgba(243, 237, 226, 0));
  backdrop-filter: blur(6px);
}

.brand {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 800;
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.brand svg {
  width: 15px;
  height: 15px;
  fill: var(--tomato);
}

.search {
  flex: 1;
  min-width: 0;
  height: 38px;
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 0 13px;
  border-radius: 999px;
  background: var(--card);
  border: 1px solid var(--line);
  box-shadow: 0 4px 12px rgba(27, 42, 35, 0.04);
}

.search svg {
  width: 14px;
  height: 14px;
  flex: none;
  fill: none;
  stroke: var(--muted);
  stroke-width: 2;
  stroke-linecap: round;
}

.search input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  font-size: 12px;
}

.search input::placeholder {
  color: var(--muted);
}

.search input::-webkit-search-cancel-button {
  display: none;
}

.search-clear {
  width: 16px;
  height: 16px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: rgba(27, 42, 35, 0.12);
  color: var(--muted);
  font-size: 12px;
  line-height: 1;
}

.icon-btn {
  position: relative;
  width: 38px;
  height: 38px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 50%;
  background: var(--card);
  color: var(--ink);
}

.icon-btn svg {
  width: 17px;
  height: 17px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.icon-btn .dot {
  position: absolute;
  top: 9px;
  right: 9px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--tomato);
  border: 1.5px solid var(--card);
}

/* ---------- Hero ---------- */
.hero-wrap {
  padding: 2px 18px 0;
}

.hero {
  position: relative;
  min-height: 236px;
  padding: 21px 20px 20px;
  border-radius: 26px;
  overflow: hidden;
  color: #fff5e7;
  background:
    radial-gradient(circle at 84% 16%, rgba(255, 214, 126, 0.38), transparent 34%),
    radial-gradient(circle at 10% 112%, rgba(120, 31, 12, 0.55), transparent 50%),
    linear-gradient(132deg, #ec7040 0%, #df5128 48%, #b93316 100%);
  box-shadow: 0 18px 34px rgba(197, 63, 29, 0.28);
  animation: rise 0.6s cubic-bezier(0.2, 0.8, 0.2, 1) both;
}

.hero::after {
  content: "";
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.16) 0.7px, transparent 0.7px);
  background-size: 7px 7px;
  opacity: 0.28;
  pointer-events: none;
}

.hero-copy {
  position: relative;
  z-index: 2;
  max-width: 66%;
}

.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 9px;
  border: 1px solid rgba(255, 245, 231, 0.38);
  border-radius: 999px;
  color: #ffe8cd;
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.14em;
  margin-bottom: 12px;
}

.live-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #ffd88f;
  box-shadow: 0 0 0 3px rgba(255, 216, 143, 0.2);
}

.hero-product {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  margin: 0;
  font-family: var(--display);
  font-size: 25px;
  font-weight: 900;
  line-height: 1.18;
  letter-spacing: 0.01em;
  text-shadow: 0 2px 0 rgba(120, 31, 12, 0.16);
}

.hero-price {
  display: flex;
  align-items: baseline;
  gap: 7px;
  margin-top: 9px;
}

.hero-price b {
  font-family: var(--display);
  font-size: 34px;
  font-weight: 900;
  line-height: 1;
  letter-spacing: -0.02em;
  color: #ffd88f;
}

.hero-price b small {
  font-size: 16px;
}

.hero-price s {
  font-size: 11px;
  color: rgba(255, 245, 231, 0.56);
}

.hero-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 9px;
  font-size: 9.5px;
  color: rgba(255, 245, 231, 0.72);
}

.hero-bar {
  width: 92px;
  height: 5px;
  flex: none;
  border-radius: 99px;
  background: rgba(255, 245, 231, 0.2);
  overflow: hidden;
}

.hero-bar-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: #ffd88f;
  transition: width 0.6s ease;
}

.hero-actions {
  display: flex;
  align-items: center;
  gap: 11px;
  margin-top: 15px;
}

.hero-cta {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex: none;
  white-space: nowrap;
  padding: 9px 15px;
  border-radius: 999px;
  background: #fff5e7;
  color: #a83215;
  font-size: 12px;
  font-weight: 800;
  letter-spacing: 0.04em;
  box-shadow: 0 8px 18px rgba(90, 22, 6, 0.22);
  transition: transform 0.2s ease;
}

.hero-cta:active {
  transform: scale(0.96);
}

.hero-cta span {
  font-size: 14px;
  line-height: 1;
}

.hero-countdown {
  display: flex;
  align-items: center;
  gap: 3px;
  flex: none;
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  font-size: 10px;
  color: rgba(255, 245, 231, 0.68);
  white-space: nowrap;
}

.hero-countdown span {
  min-width: 23px;
  height: 23px;
  padding: 0 4px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  background: rgba(27, 42, 35, 0.28);
  color: #fff5e7;
  font-size: 10.5px;
  font-weight: 800;
  letter-spacing: 0.04em;
}

/* Hero 右侧装饰 */
.hero-art {
  position: absolute;
  right: -6px;
  bottom: 0;
  width: 162px;
  height: 180px;
  z-index: 1;
  pointer-events: none;
}

.orb {
  position: absolute;
  border-radius: 50%;
  border: 1px solid rgba(255, 245, 231, 0.24);
}

.orb-1 {
  width: 148px;
  height: 148px;
  right: 8px;
  top: 14px;
}

.orb-2 {
  width: 104px;
  height: 104px;
  right: 30px;
  top: 36px;
  background: rgba(255, 216, 143, 0.1);
}

.hero-product-icon {
  position: absolute;
  right: 34px;
  top: 44px;
  width: 76px;
  height: 76px;
  color: #ffe3b4;
  opacity: 0.95;
  transform: rotate(-6deg);
}

.sticker {
  position: absolute;
  right: 12px;
  top: 4px;
  width: 54px;
  height: 54px;
  display: grid;
  place-content: center;
  text-align: center;
  border-radius: 50%;
  background: #ffd88f;
  color: #8f2a10;
  font-family: var(--display);
  font-size: 15px;
  font-weight: 900;
  line-height: 1;
  transform: rotate(9deg);
  box-shadow: 0 8px 18px rgba(90, 22, 6, 0.24);
}

.sticker small {
  font-family: inherit;
  font-size: 8px;
  font-weight: 700;
}

.hero-num {
  position: absolute;
  right: 16px;
  bottom: 4px;
  font-family: var(--display);
  font-size: 52px;
  font-weight: 900;
  line-height: 1;
  color: rgba(255, 245, 231, 0.1);
}

.hero-empty {
  margin-top: 20px;
}

/* ---------- 秒杀横滑 ---------- */
.deal-scroll {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  margin: 0 -18px;
  padding: 2px 18px 6px;
  scroll-snap-type: x mandatory;
}

.deal-card {
  flex: 0 0 138px;
  scroll-snap-align: start;
  cursor: pointer;
  padding: 10px 10px 11px;
  border-radius: 18px;
  border: 1px solid var(--line);
  background: var(--card);
  box-shadow: 0 8px 18px rgba(27, 42, 35, 0.05);
}

.deal-thumb {
  position: relative;
  height: 96px;
  border-radius: 13px;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.deal-thumb svg {
  width: 52px;
  height: 52px;
  filter: drop-shadow(0 5px 8px rgba(27, 42, 35, 0.12));
}

.deal-state {
  position: absolute;
  left: 7px;
  top: 7px;
  padding: 3px 6px;
  border-radius: 999px;
  background: var(--tomato);
  color: #fff5e7;
  font-size: 8px;
  font-weight: 800;
  letter-spacing: 0.06em;
}

.deal-state.soon {
  background: var(--ink);
}

.deal-name {
  margin: 9px 0 0;
  font-size: 12px;
  font-weight: 700;
  line-height: 1.35;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.deal-price {
  display: flex;
  align-items: baseline;
  gap: 5px;
  margin-top: 5px;
}

.deal-price b {
  font-family: var(--display);
  font-size: 18px;
  font-weight: 900;
  color: var(--tomato-deep);
  letter-spacing: -0.02em;
}

.deal-price b small {
  font-size: 10px;
}

.deal-price s {
  font-size: 9px;
  color: var(--muted);
}

.deal-bar {
  height: 4px;
  margin-top: 7px;
  border-radius: 99px;
  background: rgba(228, 87, 46, 0.14);
  overflow: hidden;
}

.deal-bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--tomato);
  transition: width 0.6s ease;
}

.deal-foot {
  display: flex;
  justify-content: space-between;
  margin-top: 6px;
  font-size: 8.5px;
  color: var(--muted);
}

/* ---------- 商品双列 ---------- */
.product-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 11px;
}

.product-link {
  display: block;
  min-width: 0;
}

.home-footer {
  display: flex;
  justify-content: space-between;
  padding: 26px 18px 4px;
  font-size: 8px;
  letter-spacing: 0.14em;
  color: rgba(139, 148, 140, 0.8);
}

/* ---------- 骨架 ---------- */
.loading-wrap {
  padding: 2px 18px 0;
}

.hero-skeleton {
  height: 236px;
  border-radius: 26px;
}

.skeleton-row {
  display: flex;
  gap: 10px;
  margin: 24px -18px 0;
  padding: 0 18px;
  overflow: hidden;
}

.deal-skeleton {
  flex: 0 0 138px;
  height: 196px;
  border-radius: 18px;
}

.skeleton-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 11px;
  margin-top: 24px;
}

.card-skeleton {
  height: 232px;
  border-radius: 18px;
}

.error-wrap {
  padding-top: 18px;
}
</style>
