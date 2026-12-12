<template>
  <!-- 按钮类型、以及「没有任何可渲染子节点」的目录都不出节点 -->
  <template v-if="!isButton">
    <el-sub-menu v-if="childMenus.length > 0" :index="groupKey">
      <template #title>
        <el-icon v-if="item.icon"><component :is="item.icon" /></el-icon>
        <span>{{ item.name }}</span>
      </template>

      <sidebar-item
        v-for="child in childMenus"
        :key="child.id"
        :item="child"
        :base-path="fullPath"
      />
    </el-sub-menu>

    <el-menu-item v-else-if="item.type === 2" :index="fullPath" @click="handleMenuClick">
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

/**
 * 这个节点最终会不会渲染出可见菜单
 * <p>
 * 页面菜单（type=2）恒可渲染；目录（type=1）只有在「至少有一个可渲染子节点」时才有意义。
 * 少了这一条，角色只勾了目录、没勾任何子页面时，侧栏会出现一个点了没反应的死节点
 * （角色分配是父子独立勾选，很容易出现这种组合）。
 */
function isRenderable(menu: MenuItem): boolean {
  if (menu.type === 3) return false
  const children = (menu.children ?? []).filter(isRenderable)
  return menu.type === 2 || children.length > 0
}

const childMenus = computed(() => (props.item.children ?? []).filter(isRenderable))

/** 目录节点的菜单索引只要唯一即可，path 缺失时退化为 id */
const groupKey = computed(() => props.item.path || `menu-${props.item.id}`)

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
