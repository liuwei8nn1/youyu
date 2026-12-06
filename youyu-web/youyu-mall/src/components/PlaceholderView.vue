<script setup>
defineProps({
  kicker: { type: String, default: 'COMING SOON' },
  title: { type: String, required: true },
  desc: { type: String, default: '' }
})
</script>

<template>
  <div class="placeholder">
    <div class="mark">
      <span>YY</span>
    </div>
    <span class="kicker">{{ kicker }}</span>
    <h1>{{ title }}</h1>
    <p>{{ desc }}</p>
    <router-link to="/" class="back">返回首页 →</router-link>
  </div>
</template>

<style scoped>
.placeholder {
  min-height: calc(100vh - 120px);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 40px 34px;
  animation: rise 0.5s cubic-bezier(0.2, 0.8, 0.2, 1) both;
}

.mark {
  width: 76px;
  height: 76px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid var(--line);
  background:
    radial-gradient(circle at 34% 28%, rgba(216, 163, 63, 0.35), transparent 60%),
    var(--card);
  box-shadow: var(--shadow);
  margin-bottom: 20px;
}

.mark span {
  font-family: var(--display);
  font-size: 24px;
  font-weight: 900;
  color: var(--tomato-deep);
  letter-spacing: 0.04em;
}

.kicker {
  font-size: 8.5px;
  font-weight: 800;
  letter-spacing: 0.24em;
  color: var(--tomato);
  margin-bottom: 8px;
}

h1 {
  margin: 0;
  font-family: var(--display);
  font-size: 26px;
  font-weight: 900;
  letter-spacing: 0.06em;
}

p {
  margin: 10px 0 0;
  max-width: 260px;
  font-size: 11.5px;
  line-height: 1.8;
  color: var(--muted);
}

.back {
  margin-top: 22px;
  padding: 9px 18px;
  border-radius: 999px;
  background: var(--ink);
  color: #fff5e7;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.08em;
}
</style>
