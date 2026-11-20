/**
 * 设备唯一标识
 * <p>
 * 后端 yy_user_device 以 (identity_id, user_type, device_unique_id) 做唯一键，
 * 同一浏览器每次登录必须得到同一个值，否则每次登录都会新增一条设备记录。
 * <p>
 * 只取浏览器固有特征（UA、语言、时区、分辨率、CPU 核数）拼成串后做 FNV-1a 哈希，
 * 不采集 IP：动态 IP / 代理 / VPN 会让同一台机器变成不同设备。
 */
const STORAGE_KEY = 'deviceUniqueId'

function buildDeviceUniqueId(): string {
  const raw = [
    navigator.userAgent,
    navigator.language,
    Intl.DateTimeFormat().resolvedOptions().timeZone,
    `${screen.width}x${screen.height}x${screen.colorDepth}`,
    String(navigator.hardwareConcurrency ?? 0)
  ].join('|')

  let hash = 0x811c9dc5
  for (let i = 0; i < raw.length; i++) {
    hash ^= raw.charCodeAt(i)
    hash = Math.imul(hash, 0x01000193) >>> 0
  }
  return `web-${hash.toString(16).padStart(8, '0')}`
}

/**
 * 获取（必要时生成并缓存）设备唯一标识
 */
export function getDeviceUniqueId(): string {
  const cached = localStorage.getItem(STORAGE_KEY)
  if (cached) {
    return cached
  }
  const value = buildDeviceUniqueId()
  localStorage.setItem(STORAGE_KEY, value)
  return value
}
