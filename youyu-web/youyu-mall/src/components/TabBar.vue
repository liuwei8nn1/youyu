<script setup>
import { useRoute } from 'vue-router'

const route = useRoute()

const tabs = [
  {
    path: '/',
    label: '首页',
    icon: 'M3 10.6 12 3l9 7.6V21h-6v-6H9v6H3V10.6Z'
  },
  {
    path: '/seckill',
    label: '秒杀',
    icon: 'M12 3v4m0 10v4M3 12h4m10 0h4M5.6 5.6l2.8 2.8m7.2 7.2 2.8 2.8m0-12.8-2.8 2.8M8.4 15.6l-2.8 2.8M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6Z'
  },
  {
    path: '/ai',
    label: 'AI 助理',
    icon: 'M9.81 2.38 3.45 13.56a1 1 0 0 0 .87 1.49H9l-1.82 6.57a1 1 0 0 0 1.72.94l6.36-11.18a1 1 0 0 0-.87-1.48H11l1.82-6.58a1 1 0 0 0-1.72-.94Z'
  },
  {
    path: '/profile',
    label: '我的',
    icon: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm-7 9a7 7 0 0 1 14 0'
  }
]
</script>

<template>
  <nav class="tabbar">
    <router-link
      v-for="tab in tabs"
      :key="tab.path"
      :to="tab.path"
      class="tab"
      :class="{ active: route.path === tab.path }"
    >
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path :d="tab.icon" />
      </svg>
      <span>{{ tab.label }}</span>
    </router-link>
  </nav>
</template>

<style scoped>
.tabbar {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  z-index: 40;
  width: 100%;
  max-width: var(--shell);
  height: calc(var(--tabbar-height) + env(safe-area-inset-bottom, 0px));
  padding-bottom: env(safe-area-inset-bottom, 0px);
  display: flex;
  align-items: stretch;
  background: rgba(255, 252, 246, 0.92);
  backdrop-filter: blur(14px);
  border-top: 1px solid var(--line);
}

.tab {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  color: var(--muted);
  font-size: 9.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  transition: color 0.2s ease;
}

.tab svg {
  width: 21px;
  height: 21px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.tab:first-child svg {
  fill: currentColor;
  stroke-width: 0;
}

.tab.active {
  color: var(--tomato);
}
</style>
