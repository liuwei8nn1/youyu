<template>
  <!-- 按钮类型不渲染 -->
  <template v-if="!isButton">
    <el-sub-menu v-if="hasNonButtonChildren" :index="groupKey">
      <template #title>
        <el-icon v-if="item.icon"><component :is="item.icon" /></el-icon>
        <span>{{ item.name }}</span>
      </template>

      <sidebar-item
        v-for="child in item.children"
        :key="child.id"
        :item="child"
        :base-path="fullPath"
      />
    </el-sub-menu>

    <el-menu-item v-else :index="fullPath" @click="handleMenuClick">
      <el-icon v-if="item.icon"><component :is="item.icon" /></el-icon>
      <span>{{ item.name }}</span>
    </el-menu-item>
  </template>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import type { MenuItem } from '@/types'

const props = withDefaults(defineProps<{ item: MenuItem; basePath?: string }>(), {
  basePath: ''
})

const router = useRouter()

const isButton = computed(() => props.item.type === 3)

/** 目录节点的菜单索引只要唯一即可，path 缺失时退化为 id */
const groupKey = computed(() => props.item.path || `menu-${props.item.id}`)

const hasNonButtonChildren = computed(
  () => (props.item.children ?? []).some((child) => child.type !== 3)
)

/** 子路由路径可能是相对的，需要拼上父级路径 */
const fullPath = computed(() => {
  const path = props.item.path ?? ''
  if (path.startsWith('/') || !props.basePath) return path
  return props.basePath.endsWith('/') ? props.basePath + path : `${props.basePath}/${path}`
})

const handleMenuClick = () => {
  // 目录只负责展开，不跳转
  if (props.item.type === 1) return
  router.push(fullPath.value)
}
</script>
