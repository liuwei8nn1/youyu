/**
 * 网关请求签名（HMAC-SHA256 + YY-Digest 请求摘要）
 * <p>
 * 签名串与服务端 `ApiSignatureFilter#buildSignString` 必须逐字一致：
 * {@code appId \n timestamp \n nonce \n method \n rawPath \n sortedQuery \n digest}
 * <p>
 * 请求摘要统一走 `YY-Digest` 头，按请求类型选择算法标识：
 * - JSON 等原始 body：`sha-256=:BASE64:`，对 raw bytes 做 SHA-256
 * - application/x-www-form-urlencoded：`sha-256-form=:BASE64:`，对 query + body 合并后的参数规范化串做 SHA-256
 * <p>
 * 注意：这里的 secret 会随前端产物一起下发，构建混淆只能提高提取成本，
 * 不能把浏览器端签名当作安全边界；真正的兜底仍然是服务端校验与鉴权。
 */

import { sha256 as nobleSha256 } from '@noble/hashes/sha256'
import { hmac as nobleHmac } from '@noble/hashes/hmac'

// 默认值必须与网关 nacos-config/youyu-gateway.yml 中 api-sign.clients.web-app.secret 的 fallback 保持一致，
// 否则环境变量漏配时会永久验签失败。生产环境务必通过 VITE_APP_SIGN_SECRET 显式注入强密钥。
const APP_ID = (import.meta.env.VITE_APP_SIGN_APP_ID as string | undefined) || 'web-app'
const APP_SECRET = (import.meta.env.VITE_APP_SIGN_SECRET as string | undefined) || 'web-secret-key'

/** 获取签名/加密共用的 appSecret（供响应解密使用） */
export function getAppSecret(): string {
  return APP_SECRET
}

/**
 * 服务端与客户端的时钟偏差（毫秒）：`Date.now() + clockOffsetMs` 约等于服务端时间。
 *
 * 网关的 `YY-Timestamp` 校验有 60 秒时间窗，客户端系统时间不准会直接导致所有请求
 * 验签失败（401 + 401001）。这不是罕见情况：
 * - 双系统（Windows/Linux 共用 RTC）把硬件时钟当成本地时间写，中国时区直接差 8 小时；
 * - 长期断电后 CMOS 电池失效，开机时间回到出厂值；
 * - 虚拟机/容器从快照恢复，时钟停在快照时刻；
 * - 用户手工改过系统时间，或设备从未联网对时。
 *
 * 校正来源是网关在每个响应上注入的 `X-Server-Time`（epoch 毫秒），
 * 取不到时退化到标准 `Date` 头。因此不需要额外的"取服务端时间"接口 ——
 * 那个接口本身还得先过验签或单独开豁免，反而多一个公开端点。
 */
let clockOffsetMs = 0

/** 当前生效的时钟偏差（毫秒），仅用于排查与日志 */
export function getClockOffsetMs(): number {
  return clockOffsetMs
}

/**
 * 用一次响应的头校正时钟偏差。
 *
 * 优先读网关注入的 `X-Server-Time`（epoch 毫秒，见 gateway `ServerTimeHeaderFilter`），
 * 取不到再退化到标准 `Date` 头（秒级）。
 *
 * @param headers 响应头（axios 的 `response.headers`）
 * @returns 偏差是否发生变化（变化即说明之前的时间戳算错了，调用方可据此重签一次）
 */
export function syncServerTime(headers: Record<string, unknown> | undefined): boolean {
  const serverTime = resolveServerTime(headers)
  if (serverTime === null) {
    return false
  }
  const offset = serverTime - Date.now()
  // 小于 1.5 秒视为测量噪声（网络有往返延迟），不动它，否则每个响应都让时间戳抖动一次
  if (Math.abs(offset) < 1500) {
    return false
  }
  const changed = Math.abs(offset - clockOffsetMs) > 1500
  clockOffsetMs = offset
  return changed
}

/** 取服务端时间（毫秒）：优先 X-Server-Time，退化到 Date；都不可用返回 null。 */
function resolveServerTime(headers: Record<string, unknown> | undefined): number | null {
  if (!headers) {
    return null
  }
  const rawMillis = headers['x-server-time']
  if (typeof rawMillis === 'string' && rawMillis.trim() !== '') {
    const parsed = Number(rawMillis)
    if (Number.isFinite(parsed) && parsed > 0) {
      return parsed
    }
  }
  const rawDate = headers['date']
  if (typeof rawDate === 'string') {
    const parsed = Date.parse(rawDate)
    if (!Number.isNaN(parsed)) {
      return parsed
    }
  }
  return null
}

const textEncoder = new TextEncoder()

/**
 * Web Crypto 只在安全上下文可用：HTTPS 或 localhost。
 * 局域网 IP + http 访问时 crypto.subtle 为 undefined，此时降级到 @noble 的纯 JS 实现，
 * 保证本地联调页面也能正常签名（算法与 Web Crypto 完全一致）。
 */
function hasSubtle(): boolean {
  return !!(globalThis.crypto && globalThis.crypto.subtle)
}

/** TS 6 的 Uint8Array 泛型与 BufferSource 定义存在摩擦，这里统一收口 */
function asBufferSource(bytes: Uint8Array): BufferSource {
  return bytes as unknown as BufferSource
}

/** Uint8Array -> Base64（分块处理，避免超长数组触发参数数量上限） */
function toBase64(bytes: Uint8Array): string {
  const chunkSize = 0x8000
  let binary = ''
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize))
  }
  return btoa(binary)
}

/** SHA-256：安全上下文走 Web Crypto，非安全上下文（局域网 HTTP）走纯 JS 降级 */
async function sha256Bytes(bytes: Uint8Array): Promise<Uint8Array> {
  if (hasSubtle()) {
    return new Uint8Array(await globalThis.crypto.subtle.digest('SHA-256', asBufferSource(bytes)))
  }
  return nobleSha256(bytes)
}

/** 计算原始 body 的摘要：sha-256=:BASE64: */
export async function contentDigest(body: Uint8Array): Promise<string> {
  const hash = await sha256Bytes(body)
  return `sha-256=:${toBase64(hash)}:`
}

/** RFC 3986 编码：只保留 A-Z a-z 0-9 - . _ ~，与服务端 ParamDigest#encode 一致 */
function encodeRfc3986(value: string): string {
  return encodeURIComponent(value).replace(/[!'()*]/g, (char) =>
    `%${char.charCodeAt(0).toString(16).toUpperCase()}`
  )
}

/**
 * 表单参数规范化：query + body 合并，key 升序、同 key 的 value 也升序，
 * 重新按 RFC 3986 编码后拼成 key=value&key=value。
 * URLSearchParams 会按表单规则解码（+ 转空格、%XX 解码），与服务端容器行为一致。
 */
export function canonicalParams(pathWithQuery: string, body: string): string {
  const params = new Map<string, string[]>()
  const collect = (search: URLSearchParams): void => {
    search.forEach((value, key) => {
      const list = params.get(key)
      if (list) {
        list.push(value)
      } else {
        params.set(key, [value])
      }
    })
  }

  const queryIndex = pathWithQuery.indexOf('?')
  if (queryIndex >= 0 && queryIndex < pathWithQuery.length - 1) {
    collect(new URLSearchParams(pathWithQuery.slice(queryIndex + 1)))
  }
  if (body) {
    collect(new URLSearchParams(body))
  }

  const keys = Array.from(params.keys()).sort()
  const parts: string[] = []
  for (const key of keys) {
    const values = (params.get(key) ?? []).sort()
    if (values.length === 0) {
      values.push('')
    }
    for (const value of values) {
      parts.push(`${encodeRfc3986(key)}=${encodeRfc3986(value)}`)
    }
  }
  return parts.join('&')
}

/** 表单参数摘要：sha-256-form=:BASE64:，输入是规范化参数串 */
export async function paramDigest(pathWithQuery: string, body: string): Promise<string> {
  const canonical = canonicalParams(pathWithQuery, body)
  const hash = await sha256Bytes(textEncoder.encode(canonical))
  return `sha-256-form=:${toBase64(hash)}:`
}

/** HMAC-SHA256 后 Base64，与服务端 Mac("HmacSHA256") 输出一致 */
async function hmacSha256(secret: string, message: string): Promise<string> {
  if (hasSubtle()) {
    const key = await globalThis.crypto.subtle.importKey(
      'raw',
      asBufferSource(textEncoder.encode(secret)),
      { name: 'HMAC', hash: 'SHA-256' },
      false,
      ['sign']
    )
    const signature = await globalThis.crypto.subtle.sign(
      'HMAC',
      key,
      asBufferSource(textEncoder.encode(message))
    )
    return toBase64(new Uint8Array(signature))
  }
  const signature = nobleHmac(nobleSha256, textEncoder.encode(secret), textEncoder.encode(message))
  return toBase64(signature)
}

/** 与服务端 canonicalQuery 一致：按 "name=value" 整段字典序排序，空片段/纯空白片段剔除 */
export function canonicalQuery(rawQuery: string): string {
  if (!rawQuery) return ''
  return rawQuery
    .split('&')
    .filter((segment) => segment.trim().length > 0)
    .sort()
    .join('&')
}

/** nonce：优先 randomUUID，降级到 16 字节随机 hex（非安全上下文没有 randomUUID 但仍有 getRandomValues） */
function createNonce(): string {
  if (globalThis.crypto && typeof globalThis.crypto.randomUUID === 'function') {
    return globalThis.crypto.randomUUID().replace(/-/g, '')
  }
  const bytes = new Uint8Array(16)
  if (globalThis.crypto && typeof globalThis.crypto.getRandomValues === 'function') {
    globalThis.crypto.getRandomValues(bytes)
  } else {
    for (let i = 0; i < bytes.length; i++) {
      bytes[i] = Math.floor(Math.random() * 256)
    }
  }
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
}

/**
 * 生成签名头
 *
 * @param method        HTTP 方法（大写）
 * @param pathWithQuery 网关看到的完整路径（含 /api 前缀与查询串）
 * @param digest        YY-Digest 值；无请求体时传空字符串
 */
export async function buildSignatureHeaders(
  method: string,
  pathWithQuery: string,
  digest: string
): Promise<Record<string, string>> {
  const queryIndex = pathWithQuery.indexOf('?')
  const rawPath = queryIndex >= 0 ? pathWithQuery.slice(0, queryIndex) : pathWithQuery
  const rawQuery = queryIndex >= 0 ? pathWithQuery.slice(queryIndex + 1) : ''

  // 按校正后的服务端时间取时间戳：本机时钟不准不应该让所有请求被网关拒掉
  const timestamp = String(Math.floor((Date.now() + clockOffsetMs) / 1000))
  const nonce = createNonce()

  const signString = [
    APP_ID,
    timestamp,
    nonce,
    method.toUpperCase(),
    rawPath,
    canonicalQuery(rawQuery),
    digest
  ].join('\n')

  const signature = await hmacSha256(APP_SECRET, signString)

  const headers: Record<string, string> = {
    'YY-App-Id': APP_ID,
    'YY-Timestamp': timestamp,
    'YY-Nonce': nonce,
    'YY-Signature': signature
  }
  if (digest) {
    headers['YY-Digest'] = digest
  }
  return headers
}

/**
 * 请求体序列化：只序列化一次，签名字节与实际发送字节完全相同。
 * 避免 axios 在拦截器之后再 JSON.stringify，导致摘要对不上。
 */
export function serializeRequestBody(data: unknown): {
  body: unknown
  bodyBytes: Uint8Array | null
  isJson: boolean
  isForm: boolean
} {
  if (data === undefined || data === null) {
    return { body: undefined, bodyBytes: null, isJson: false, isForm: false }
  }
  if (typeof data === 'string') {
    return { body: data, bodyBytes: textEncoder.encode(data), isJson: false, isForm: false }
  }
  if (typeof FormData !== 'undefined' && data instanceof FormData) {
    // multipart 无法在不读取流的情况下算摘要，服务端按 Content-Type 跳过校验
    return { body: data, bodyBytes: null, isJson: false, isForm: false }
  }
  if (typeof URLSearchParams !== 'undefined' && data instanceof URLSearchParams) {
    const encoded = data.toString()
    return { body: encoded, bodyBytes: textEncoder.encode(encoded), isJson: false, isForm: true }
  }
  if (typeof Blob !== 'undefined' && data instanceof Blob) {
    return { body: data, bodyBytes: null, isJson: false, isForm: false }
  }
  if (data instanceof ArrayBuffer) {
    return { body: data, bodyBytes: new Uint8Array(data), isJson: false, isForm: false }
  }

  const json = JSON.stringify(data)
  return { body: json, bodyBytes: textEncoder.encode(json), isJson: true, isForm: false }
}

/** 查询参数序列化：数组按重复 key 追加，与 axios 默认行为一致 */
export function stringifyParams(params: Record<string, unknown>): string {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value === undefined || value === null) return
    if (Array.isArray(value)) {
      value.forEach((item) => {
        if (item !== undefined && item !== null) search.append(key, String(item))
      })
      return
    }
    search.append(key, String(value))
  })
  return search.toString()
}
