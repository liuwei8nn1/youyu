import { ref } from 'vue'
import { getAuthEnums, getUserEnums, getBasicsEnums } from '@/api/enums'
import type { EnumOption } from '@/types'

const cache = new Map<string, EnumOption[]>()

/**
 * 枚举选项缓存
 * <p>
 * 枚举由服务端按服务划分白名单：auth 侧是 menuType / userType / enableStatus / roleScope，
 * user 侧只有 enableStatus，basics 侧是消息域 messageKind / messageStatus / messageCategory 等。
 * 同一个 key 在页面间共享一次请求结果。
 */
export function useEnumOptions(type: string, source: 'auth' | 'user' | 'basics' = 'auth') {
  const cacheKey = `${source}:${type}`
  const options = ref<EnumOption[]>(cache.get(cacheKey) ?? [])
  const loading = ref(false)

  async function load(force = false) {
    if (!type) return
    if (!force && cache.has(cacheKey)) {
      options.value = cache.get(cacheKey)!
      return
    }

    loading.value = true
    try {
      let res
      if (source === 'user') {
        res = await getUserEnums(type)
      } else if (source === 'basics') {
        res = await getBasicsEnums(type)
      } else {
        res = await getAuthEnums(type)
      }
      const list = res.data?.[type] ?? []
      cache.set(cacheKey, list)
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
