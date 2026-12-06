<script setup>
import { computed } from 'vue'
import { formatPrice } from '@/utils/format'

const props = defineProps({
  product: { type: Object, required: true },
  seckill: { type: Object, default: null }
})

const palettes = [
  ['#f6d9c4', '#e8b48b'],
  ['#eee3c8', '#cdb884'],
  ['#f2cfc7', '#d99b89'],
  ['#dfe7d8', '#a7bf9e'],
  ['#f4e4bc', '#dcc078'],
  ['#e6dcea', '#b8a5c8']
]

const tone = computed(() => {
  const text = String(props.product.id ?? props.product.productName ?? '')
  let hash = 0
  for (let i = 0; i < text.length; i += 1) {
    hash = (hash * 31 + text.charCodeAt(i)) >>> 0
  }
  return palettes[hash % palettes.length]
})

const stockLabel = computed(() => {
  const stock = Number(props.product.stock)
  return Number.isFinite(stock) && stock > 0 ? `${stock} 件` : '已售罄'
})
</script>

<template>
  <article class="product-card">
    <div
      class="thumb"
      :style="{ background: `linear-gradient(145deg, ${tone[0]}, ${tone[1]})` }"
    >
      <svg class="thumb-icon" viewBox="0 0 64 64" aria-hidden="true">
        <path
          d="M24 9h16v5c0 2 2 3 4 5 4 3 6 7 6 12v15a8 8 0 0 1-8 8H22a8 8 0 0 1-8-8V31c0-5 2-9 6-12 2-2 4-3 4-5V9Z"
          fill="none"
          stroke="rgba(27, 42, 35, 0.42)"
          stroke-width="2.4"
          stroke-linejoin="round"
        />
        <path d="M18 34h28" stroke="rgba(27, 42, 35, 0.26)" stroke-width="2" />
        <circle
          cx="32"
          cy="44"
          r="5"
          fill="none"
          stroke="rgba(27, 42, 35, 0.26)"
          stroke-width="2"
        />
      </svg>
      <span class="badge" :class="{ ghost: !seckill }">{{ seckill ? '秒杀' : '好物' }}</span>
    </div>

    <div class="body">
      <h3 class="name">{{ product.productName }}</h3>
      <p class="desc">{{ product.description || '集团精选 · 品质好物' }}</p>
      <div class="foot">
        <div class="price"><small>¥</small>{{ formatPrice(product.price) }}</div>
        <span class="stock" :class="{ empty: stockLabel === '已售罄' }">{{ stockLabel }}</span>
      </div>
    </div>
  </article>
</template>

<style scoped>
.product-card {
  display: flex;
  flex-direction: column;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: 18px;
  overflow: hidden;
  box-shadow: 0 8px 18px rgba(27, 42, 35, 0.05);
  animation: rise 0.5s cubic-bezier(0.2, 0.8, 0.2, 1) both;
}

.thumb {
  position: relative;
  aspect-ratio: 1 / 0.92;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.thumb::after {
  content: "";
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.5) 0.7px, transparent 0.7px);
  background-size: 6px 6px;
  opacity: 0.35;
}

.thumb-icon {
  width: 54%;
  height: 54%;
  position: relative;
  z-index: 1;
  filter: drop-shadow(0 6px 10px rgba(27, 42, 35, 0.12));
}

.badge {
  position: absolute;
  top: 9px;
  left: 9px;
  z-index: 2;
  padding: 3px 7px;
  border-radius: 999px;
  background: var(--tomato);
  color: #fff5e7;
  font-size: 8.5px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.badge.ghost {
  background: rgba(27, 42, 35, 0.16);
  color: var(--ink-soft);
}

.body {
  padding: 10px 11px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.name {
  margin: 0;
  font-size: 12.5px;
  font-weight: 700;
  line-height: 1.35;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 34px;
}

.desc {
  margin: 0;
  font-size: 9.5px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.foot {
  margin-top: 4px;
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}

.price {
  font-family: var(--display);
  font-size: 19px;
  font-weight: 900;
  color: var(--tomato-deep);
  letter-spacing: -0.02em;
}

.price small {
  font-size: 11px;
  margin-right: 1px;
}

.stock {
  font-size: 9px;
  color: var(--muted);
}

.stock.empty {
  color: var(--tomato);
}
</style>
