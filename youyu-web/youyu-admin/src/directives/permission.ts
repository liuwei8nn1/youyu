import type { Directive } from 'vue'
import { useUserStore } from '@/stores/user'

/**
 * 按钮级权限指令
 * <p>
 * 用法：`v-permission="'employee:create'"` 或 `v-permission="['employee:create', 'employee:update']"`。
 * 在 beforeMount 阶段直接移除元素，避免出现「渲染后再隐藏」的闪烁。
 * <p>
 * 前提：权限码必须在动态路由添加前就绪（见 router.beforeEach），否则刷新页面时按钮会被误删。
 */
export const permission: Directive<HTMLElement, string | string[]> = {
  beforeMount(el, binding) {
    const { hasPermission } = useUserStore()
    const codes = Array.isArray(binding.value) ? binding.value : [binding.value]
    if (!codes.some((code) => hasPermission(code))) {
      el.parentNode?.removeChild(el)
    }
  }
}
