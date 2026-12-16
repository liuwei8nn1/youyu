import http, { refreshAccessToken } from './request'
import { getAccessToken } from '@/store/session'
import { buildSignatureHeaders, contentDigest, syncServerTime } from './sign'

/** 网关视角的 SSE 接口路径（验签用完整路径，包含 /api 前缀） */
const CHAT_STREAM_PATH = '/api/ai/conversation/chat/stream'

/** 入口引导：可用性、轮数上限、预置问题、可选模型列表 */
export function fetchBootstrap() {
  return http.get('/ai/conversation/bootstrap')
}

/** 历史会话列表 */
export function fetchConversations() {
  return http.get('/ai/conversation/list')
}

/** 会话详情（完整消息流） */
export function fetchConversationDetail(id) {
  return http.get('/ai/conversation/detail', { params: { id } })
}

/** 删除会话 */
export function deleteConversation(id) {
  return http.post('/ai/conversation/delete', null, { params: { id } })
}

/**
 * 发送消息并以 SSE 流式接收事件。
 * <p>
 * 不能用 axios（无法逐块读流），改为 fetch + 网关签名头；支持 access token 过期自动续期重试一次。
 *
 * @param {object} payload { conversationId?, text, productId?, modelId? }
 * @param {object} handlers { onMeta, onDelta, onSources, onDone, onError }
 * @param {object} options { signal } 中断信号
 */
export async function streamChat(payload, handlers = {}, { signal } = {}) {
  let retried = false
  let signRetried = false
  while (true) {
    const token = getAccessToken()
    const body = JSON.stringify(payload)
    const digest = await contentDigest(new TextEncoder().encode(body))
    const signHeaders = await buildSignatureHeaders('POST', CHAT_STREAM_PATH, digest)
    const headers = {
      ...signHeaders,
      'Content-Type': 'application/json',
      Accept: 'text/event-stream'
    }
    if (token) {
      headers.Authorization = `Bearer ${token}`
    }

    let response
    try {
      response = await fetch(CHAT_STREAM_PATH, {
        method: 'POST',
        headers,
        body,
        signal
      })
    } catch (e) {
      if (e?.name === 'AbortError') {
        return
      }
      throw new Error('网络异常，请稍后再试')
    }

    const adjusted = syncServerTime(response.headers)

    // 时钟偏差导致验签失败时，按响应头校正后重签一次
    if ((response.status === 400 || response.status === 401) && !signRetried && adjusted) {
      signRetried = true
      continue
    }

    if (response.status === 401 && !retried) {
      retried = true
      await refreshAccessToken()
      continue
    }

    if (!response.ok) {
      const message = await readErrorMessage(response)
      throw new Error(message || 'AI 服务暂不可用')
    }

    const contentType = response.headers.get('content-type') || ''
    if (!contentType.includes('text/event-stream')) {
      // 网关/服务异常时可能返回普通 JSON（例如 200 + 业务码 401002）
      const text = await response.text()
      let bodyJson = null
      try {
        bodyJson = JSON.parse(text)
      } catch {
        // ignore
      }
      const code = String(bodyJson?.code ?? '')
      if ((code === '401002' || code === '401001') && !retried) {
        retried = true
        await refreshAccessToken()
        continue
      }
      if (code && code !== '200') {
        throw new Error(bodyJson?.message || 'AI 服务暂不可用')
      }
      throw new Error('AI 返回格式异常')
    }

    await consumeSse(response.body, handlers)
    return
  }
}

async function readErrorMessage(response) {
  try {
    const text = await response.text()
    if (!text) return ''
    const data = JSON.parse(text)
    return data?.message || ''
  } catch {
    return ''
  }
}

async function consumeSse(body, handlers) {
  if (!body) {
    throw new Error('AI 服务暂不可用')
  }
  const reader = body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  while (true) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    buffer = buffer.replace(/\r\n/g, '\n')
    let index = buffer.indexOf('\n\n')
    while (index >= 0) {
      const block = buffer.slice(0, index)
      buffer = buffer.slice(index + 2)
      dispatchEventBlock(block, handlers)
      index = buffer.indexOf('\n\n')
    }
  }
  buffer += decoder.decode()
  if (buffer.trim()) {
    dispatchEventBlock(buffer.replace(/\r\n/g, '\n'), handlers)
  }
}

function dispatchEventBlock(block, handlers) {
  let eventName = 'message'
  const dataLines = []
  for (const rawLine of block.split('\n')) {
    const line = rawLine.trimEnd()
    if (!line || line.startsWith(':')) continue
    if (line.startsWith('event:')) {
      eventName = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart())
    }
  }
  if (dataLines.length === 0) return
  const rawData = dataLines.join('\n')
  let data = rawData
  try {
    data = JSON.parse(rawData)
  } catch {
    // 非 JSON 数据按原文透传
  }

  if (eventName === 'meta') {
    handlers.onMeta?.(data)
  } else if (eventName === 'delta') {
    handlers.onDelta?.(data?.text ?? '')
  } else if (eventName === 'sources') {
    handlers.onSources?.(data?.sources ?? [])
  } else if (eventName === 'done') {
    handlers.onDone?.(data?.answer ?? '')
  } else if (eventName === 'error') {
    handlers.onError?.(data?.message || 'AI 服务暂不可用')
  }
}