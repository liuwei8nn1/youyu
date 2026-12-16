/**
 * 网关请求签名（HMAC-SHA256 + YY-Digest 请求摘要）
 * <p>
 * 签名串与网关 `ApiSignatureFilter#buildSignString` 逐字一致：
 * appId \n timestamp \n nonce \n method \n rawPath \n sortedQuery \n digest
 * <p>
 * 与管理端 `youyu-admin/src/utils/sign.ts` 保持同一套算法，只是改为纯 JS。
 */

const APP_ID = import.meta.env.VITE_APP_SIGN_APP_ID || 'web-app'
const APP_SECRET = import.meta.env.VITE_APP_SIGN_SECRET || 'web-secret-key'
// 客户端时钟偏差会让网关验签失败（401 + 401001），由 syncServerTime 按 X-Server-Time 校正后重签一次

const RESP_SALT = 'resp'
const IV_LENGTH = 12
const textEncoder = new TextEncoder()

export function getAppSecret() {
  return APP_SECRET
}

// ==================== 服务端时钟校正 ====================

let clockOffsetMs = 0

export function getClockOffsetMs() {
  return clockOffsetMs
}

export function syncServerTime(headers) {
  const serverTime = resolveServerTime(headers)
  if (serverTime === null) {
    return false
  }
  const offset = serverTime - Date.now()
  if (Math.abs(offset) < 1500) {
    return false
  }
  const changed = Math.abs(offset - clockOffsetMs) > 1500
  clockOffsetMs = offset
  return changed
}

function resolveServerTime(headers) {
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

// ==================== 摘要 ====================

function assertSecureContext() {
  if (!globalThis.crypto || !globalThis.crypto.subtle) {
    throw new Error('当前页面不是安全上下文（HTTPS 或 localhost），无法进行请求签名')
  }
}

function toBase64(buffer) {
  const bytes = new Uint8Array(buffer)
  const chunkSize = 0x8000
  let binary = ''
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize))
  }
  return btoa(binary)
}

export async function contentDigest(body) {
  const hash = await crypto.subtle.digest('SHA-256', body)
  return `sha-256=:${toBase64(hash)}:`
}

function encodeRfc3986(value) {
  return encodeURIComponent(value).replace(/[!'()*]/g, (char) =>
    `%${char.charCodeAt(0).toString(16).toUpperCase()}`
  )
}

export function canonicalParams(pathWithQuery, body) {
  const params = new Map()
  const collect = (search) => {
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
  const parts = []
  for (const key of keys) {
    const values = (params.get(key) || []).sort()
    if (values.length === 0) {
      values.push('')
    }
    for (const value of values) {
      parts.push(`${encodeRfc3986(key)}=${encodeRfc3986(value)}`)
    }
  }
  return parts.join('&')
}

export async function paramDigest(pathWithQuery, body) {
  const canonical = canonicalParams(pathWithQuery, body)
  const hash = await crypto.subtle.digest('SHA-256', textEncoder.encode(canonical))
  return `sha-256-form=:${toBase64(hash)}:`
}

async function hmacSha256(secret, message) {
  const key = await crypto.subtle.importKey(
    'raw',
    textEncoder.encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  )
  const signature = await crypto.subtle.sign('HMAC', key, textEncoder.encode(message))
  return toBase64(signature)
}

export function canonicalQuery(rawQuery) {
  if (!rawQuery) return ''
  return rawQuery
    .split('&')
    .filter((segment) => segment.trim().length > 0)
    .sort()
    .join('&')
}

function createNonce() {
  if (typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID().replace(/-/g, '')
  }
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
}

export async function buildSignatureHeaders(method, pathWithQuery, digest) {
  assertSecureContext()

  const queryIndex = pathWithQuery.indexOf('?')
  const rawPath = queryIndex >= 0 ? pathWithQuery.slice(0, queryIndex) : pathWithQuery
  const rawQuery = queryIndex >= 0 ? pathWithQuery.slice(queryIndex + 1) : ''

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

  const headers = {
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

// ==================== 请求体 ====================

export function serializeRequestBody(data) {
  if (data === undefined || data === null) {
    return { body: undefined, bodyBytes: null, isJson: false, isForm: false }
  }
  if (typeof data === 'string') {
    return { body: data, bodyBytes: textEncoder.encode(data), isJson: false, isForm: false }
  }
  if (typeof FormData !== 'undefined' && data instanceof FormData) {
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

export function stringifyParams(params) {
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

// ==================== 响应解密（AES-256-GCM） ====================

function fromBase64(base64) {
  const binary = atob(base64)
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i)
  }
  return bytes
}

async function deriveKey(secret) {
  assertSecureContext()
  const digest = await crypto.subtle.digest('SHA-256', textEncoder.encode(secret + RESP_SALT))
  return crypto.subtle.importKey('raw', digest, { name: 'AES-GCM' }, false, ['decrypt'])
}

export async function decryptData(cipherText, secret) {
  const data = fromBase64(cipherText)
  if (data.length <= IV_LENGTH) {
    throw new Error('密文长度非法')
  }
  const iv = data.slice(0, IV_LENGTH)
  const cipherBody = data.slice(IV_LENGTH)
  const key = await deriveKey(secret)
  const plainBuffer = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv },
    key,
    cipherBody
  )
  return new TextDecoder().decode(plainBuffer)
}
