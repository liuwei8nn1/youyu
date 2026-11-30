import { CLIENT_TYPE } from '@/constants/terminal'

/**
 * 设备唯一标识
 * <p>
 * 后端 `yy_user_device` 以 (identity_id, user_type, device_unique_id) 做唯一键，
 * 同一浏览器每次登录必须得到同一个值，否则每次登录都会新增一条设备记录。
 * <p>
 * 只取浏览器固有特征（UA、语言、时区、分辨率、CPU 核数）拼成串后做 FNV-1a 哈希，
 * 不采集 IP：动态 IP / 代理 / VPN 会让同一台机器变成不同设备。
 * <p>
 * <b>端类型要拼进哈希</b>：唯一键里没有端类型，同一个浏览器同时开管理端和 H5 会算出同一个
 * 哈希 → 两条设备记录冲突。把端类型放进种子（`web_pc-xxxxxxxx`），「一台设备上的一个端」
 * 就是一条设备记录，数据库和仓储都不用改。
 * <p>
 * 缓存按端类型分开存（`deviceUniqueId:WEB_PC`）：同一浏览器里 H5 与管理端互不影响。
 */
const STORAGE_PREFIX = 'deviceUniqueId:'

// 早期版本只按 UA 哈希、不带端类型（key 是 'deviceUniqueId'）。留着它只会让同一个浏览器
// 在「在线用户」里留下一条对不上的旧设备记录，直接清掉。
localStorage.removeItem('deviceUniqueId')

function buildDeviceUniqueId(clientType: string): string {
  const raw = [
    clientType,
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
  return `${clientType.toLowerCase()}-${hash.toString(16).padStart(8, '0')}`
}

/**
 * 获取（必要时生成并缓存）设备唯一标识
 *
 * @param clientType 终端类型 code，默认按电脑网页
 */
export function getDeviceUniqueId(clientType: string = CLIENT_TYPE): string {
  const storageKey = STORAGE_PREFIX + clientType
  const cached = localStorage.getItem(storageKey)
  if (cached) {
    return cached
  }
  const value = buildDeviceUniqueId(clientType)
  localStorage.setItem(storageKey, value)
  return value
}
