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

// 默认值必须与网关 nacos-config/youyu-gateway.yml 中 api-sign.secrets.web-app 的 fallback 保持一致，
// 否则环境变量漏配时会永久验签失败。生产环境务必通过 VITE_APP_SIGN_SECRET 显式注入强密钥。
const APP_ID = (import.meta.env.VITE_APP_SIGN_APP_ID as string | undefined) || 'web-app'
const APP_SECRET = (import.meta.env.VITE_APP_SIGN_SECRET as string | undefined) || 'web-secret-key'

/** 获取签名/加密共用的 appSecret（供响应解密使用） */
export function getAppSecret(): string {
  return APP_SECRET
}

const textEncoder = new TextEncoder()

/**
 * Web Crypto 只在安全上下文可用：HTTPS 或 localhost。
 * 用局域网 IP + http 访问管理端时签名会不可用，这里给出明确提示，避免排查半天。
 */
function assertSecureContext(): void {
  if (!globalThis.crypto || !globalThis.crypto.subtle) {
    throw new Error('当前页面不是安全上下文（HTTPS 或 localhost），无法进行请求签名')
  }
}

/** TS 6 的 Uint8Array 泛型与 BufferSource 定义存在摩擦，这里统一收口 */
function asBufferSource(bytes: Uint8Array): BufferSource {
  return bytes as unknown as BufferSource
}

/** ArrayBuffer -> Base64（分块处理，避免超长数组触发参数数量上限） */
function toBase64(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer)
  const chunkSize = 0x8000
  let binary = ''
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize))
  }
  return btoa(binary)
}

/** 计算原始 body 的摘要：sha-256=:BASE64: */
export async function contentDigest(body: Uint8Array): Promise<string> {
  const hash = await crypto.subtle.digest('SHA-256', asBufferSource(body))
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
  const hash = await crypto.subtle.digest('SHA-256', asBufferSource(textEncoder.encode(canonical)))
  return `sha-256-form=:${toBase64(hash)}:`
}

/** HMAC-SHA256 后 Base64，与服务端 Mac("HmacSHA256") 输出一致 */
async function hmacSha256(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey(
    'raw',
    asBufferSource(textEncoder.encode(secret)),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  )
  const signature = await crypto.subtle.sign('HMAC', key, asBufferSource(textEncoder.encode(message)))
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

/** nonce：优先 randomUUID，降级到 16 字节随机 hex */
function createNonce(): string {
  if (typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID().replace(/-/g, '')
  }
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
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
  assertSecureContext()

  const queryIndex = pathWithQuery.indexOf('?')
  const rawPath = queryIndex >= 0 ? pathWithQuery.slice(0, queryIndex) : pathWithQuery
  const rawQuery = queryIndex >= 0 ? pathWithQuery.slice(queryIndex + 1) : ''

  const timestamp = String(Math.floor(Date.now() / 1000))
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
