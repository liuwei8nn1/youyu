<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import TabBar from '@/components/TabBar.vue'

const route = useRoute()
const showTab = computed(() => !route.meta.hideTab)
</script>

<template>
  <main class="app-main" :class="{ 'no-tab': !showTab }">
    <router-view />
  </main>
  <TabBar v-if="showTab" />
</template>
