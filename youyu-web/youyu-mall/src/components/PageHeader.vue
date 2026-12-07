<script setup>
import { useRouter } from 'vue-router'

defineProps({
  title: { type: String, required: true },
  kicker: { type: String, default: '' }
})

const router = useRouter()

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    router.push('/')
  }
}
</script>

<template>
  <header class="page-header">
    <button class="back" type="button" aria-label="返回" @click="goBack">←</button>
    <div class="titles">
      <span v-if="kicker" class="kicker">{{ kicker }}</span>
      <h1>{{ title }}</h1>
    </div>
    <span class="spacer"></span>
  </header>
</template>

<style scoped>
.page-header {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: calc(env(safe-area-inset-top, 0px) + 12px) 18px 12px;
  background: linear-gradient(180deg, var(--paper) 76%, rgba(243, 237, 226, 0));
  backdrop-filter: blur(6px);
}

.back {
  width: 34px;
  height: 34px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 50%;
  background: var(--card);
  font-size: 16px;
  line-height: 1;
  color: var(--ink);
}

.titles {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.kicker {
  font-size: 8.5px;
  font-weight: 800;
  letter-spacing: 0.22em;
  color: var(--tomato);
}

h1 {
  margin: 0;
  font-family: var(--display);
  font-size: 18px;
  font-weight: 900;
  letter-spacing: 0.04em;
  line-height: 1.1;
}

.spacer {
  flex: 1;
}
</style>
