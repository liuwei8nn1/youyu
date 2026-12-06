/**
 * 价格展示：去掉无意义的尾随 0，最多两位小数
 */
export function formatPrice(value) {
  const num = Number(value)
  if (!Number.isFinite(num)) {
    return '0'
  }
  return num.toFixed(2).replace(/\.?0+$/, '')
}

/**
 * 解析后端 LocalDateTime 字符串
 */
export function parseDateTime(value) {
  if (!value) {
    return null
  }
  const date = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(date.getTime()) ? null : date
}

/**
 * 秒数格式化为 HH:MM:SS
 */
export function formatCountdown(totalSeconds) {
  const seconds = Math.max(0, Math.floor(totalSeconds))
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  const rest = seconds % 60
  const pad = (n) => String(n).padStart(2, '0')
  return { hours: pad(hours), minutes: pad(minutes), seconds: pad(rest) }
}
