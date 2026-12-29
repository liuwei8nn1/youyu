/**
 * 响应数据解密（AES-256-GCM）
 * <p>
 * 与服务端 {@code AesEncryptor} 保持一致：
 * - 密钥派生：sha256(secret + salt) 取 32 字节
 * - 加密模式：AES-GCM，12 字节 IV，128 位认证 tag
 * - 密文格式：Base64(iv[12] + ciphertext + tag[16])
 * <p>
 * 密钥与签名共用同一把 appSecret（环境变量 VITE_APP_SIGN_SECRET），
 * 但派生时加盐 "resp" 与签名 HMAC 隔离。
 */

import { gcm } from '@noble/ciphers/aes'
import { sha256 as nobleSha256 } from '@noble/hashes/sha256'

// 与后端 ResponseEncryptProperties.salt 保持一致
const SALT = 'resp'
const IV_LENGTH = 12

const textEncoder = new TextEncoder()

/** TS 6 的 Uint8Array 泛型与 BufferSource 定义存在摩擦，这里统一收口 */
function asBufferSource(bytes: Uint8Array): BufferSource {
  return bytes as unknown as BufferSource
}

/** Base64 -> Uint8Array */
function fromBase64(base64: string): Uint8Array {
  const binary = atob(base64)
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i)
  }
  return bytes
}

/** 派生 AES-256 密钥：sha256(secret + salt) */
async function deriveKey(secret: string): Promise<CryptoKey> {
  const digest = await globalThis.crypto.subtle.digest(
    'SHA-256',
    asBufferSource(textEncoder.encode(secret + SALT))
  )
  return globalThis.crypto.subtle.importKey('raw', digest, { name: 'AES-GCM' }, false, ['decrypt'])
}

/** Web Crypto 可用时（HTTPS / localhost）走原生实现，非安全上下文返回 null */
function hasSubtle(): boolean {
  return !!(globalThis.crypto && globalThis.crypto.subtle)
}

/**
 * 解密响应 data（密文为 Base64(iv + ciphertext + tag)）
 *
 * @param cipherText Base64 密文
 * @param secret     对称密钥（与签名 appSecret 一致）
 * @returns 解密后的 JSON 字符串
 */
export async function decryptData(cipherText: string, secret: string): Promise<string> {
  const data = fromBase64(cipherText)
  if (data.length <= IV_LENGTH) {
    throw new Error('密文长度非法')
  }
  const iv = data.slice(0, IV_LENGTH)
  const cipherBody = data.slice(IV_LENGTH)

  // 局域网 IP + http 时 crypto.subtle 不可用，降级到纯 JS AES-GCM 实现。
  if (!hasSubtle()) {
    const key = nobleSha256(textEncoder.encode(secret + SALT))
    const plain = gcm(key, iv).decrypt(cipherBody)
    return new TextDecoder().decode(plain)
  }

  const key = await deriveKey(secret)
  const plainBuffer = await globalThis.crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: asBufferSource(iv) },
    key,
    asBufferSource(cipherBody)
  )
  return new TextDecoder().decode(plainBuffer)
}

export { SALT }
