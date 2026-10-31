import { ref } from 'vue'
import { getEnums } from '@/api/enums'
import type { EnumOption } from '@/types'

const cache = new Map<string, EnumOption[]>()

/**
 * 枚举选项缓存
 * <p>
 * 同一枚举在页面间共享一次请求结果；需要刷新时调用 load(true)。
 */
export function useEnumOptions(type: string) {
  const options = ref<EnumOption[]>(cache.get(type) ?? [])
  const loading = ref(false)

  async function load(force = false) {
    if (!type) return
    if (!force && cache.has(type)) {
      options.value = cache.get(type)!
      return
    }

    loading.value = true
    try {
      const res = await getEnums(type)
      const list = res.data?.[type] ?? []
      cache.set(type, list)
      options.value = list
    } finally {
      loading.value = false
    }
  }

  load().catch(() => {
    // 请求层已统一提示错误，这里只避免未处理的 Promise
  })

  return { options, loading, load }
}
