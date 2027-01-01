<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  deleteConversation,
  fetchBootstrap,
  fetchConversationDetail,
  fetchConversations,
  fetchMessageToolCalls,
  streamChat
} from '@/api/ai'
import { fetchProductDetail } from '@/api/mall'
import { auth } from '@/store/auth'
import { formatPrice, parseDateTime } from '@/utils/format'
import { toast } from '@/utils/toast'

const route = useRoute()
const router = useRouter()

const bootstrap = ref({
  available: false,
  presetQuestions: [],
  models: []
})
const loading = ref(true)
const loadError = ref('')
const messages = ref([])
const conversations = ref([])
const conversationId = ref(null)
const input = ref('')
const sending = ref(false)
const showHistory = ref(false)
const selectedModelId = ref(localStorage.getItem('aiModelId') || '')
const product = ref(null)
const messagesRef = ref(null)

let abortController = null

const models = computed(() => bootstrap.value.models || [])
const available = computed(() => !!bootstrap.value.available)
const isLogin = computed(() => auth.isLogin())
const productId = computed(() => {
  const raw = route.query.productId
  return typeof raw === 'string' ? raw : ''
})
const presetQuestions = computed(() => bootstrap.value.presetQuestions || [])
const canSend = computed(
  () =>
    isLogin.value &&
    available.value &&
    !sending.value &&
    !loading.value &&
    input.value.trim().length > 0
)

function formatTokens(tokens) {
  const num = Number(tokens) || 0
  if (num >= 1000) {
    return `${(num / 1000).toFixed(num % 1000 === 0 ? 0 : 1)}K`
  }
  return String(num)
}

/** 后端 sources 为数组；null / 非数组一律按无来源处理 */
function normalizeSources(raw) {
  if (!Array.isArray(raw)) return []
  return raw.filter((item) => item && typeof item === 'object')
}

function normalizeToolCall(raw) {
  if (!raw || typeof raw !== 'object') return null
  return {
    callIndex: Number(raw.callIndex) || 0,
    toolCallId: raw.toolCallId || '',
    toolName: raw.toolName || '工具',
    arguments: raw.arguments || '',
    result: raw.result ?? '',
    status: raw.status ?? null,
    errorCode: raw.errorCode || '',
    elapsedMs: raw.elapsedMs ?? null,
    truncated: !!raw.truncated,
    loadingFull: false
  }
}

function normalizeToolCalls(raw) {
  if (!Array.isArray(raw)) return []
  return raw
    .map(normalizeToolCall)
    .filter(Boolean)
    .sort((a, b) => a.callIndex - b.callIndex)
}

function upsertToolCall(message, data, patch = {}) {
  if (!message || !data) return
  const callIndex = Number(data.callIndex)
  if (!Number.isFinite(callIndex)) return
  if (!Array.isArray(message.toolCalls)) message.toolCalls = []
  let tool = message.toolCalls.find((item) => item.callIndex === callIndex)
  if (!tool) {
    tool = normalizeToolCall({ ...data, callIndex })
    message.toolCalls.push(tool)
    message.toolCalls.sort((a, b) => a.callIndex - b.callIndex)
  }
  Object.assign(tool, data, patch, { callIndex })
}

function toolStatusText(tool) {
  if (tool.status === 1) return '成功'
  if (tool.status === 0) return '失败'
  if (tool.status === 2) return '超时'
  return '运行中'
}

function prettyJson(raw) {
  if (raw === null || raw === undefined || raw === '') return ''
  if (typeof raw !== 'string') {
    try {
      return JSON.stringify(raw, null, 2)
    } catch {
      return String(raw)
    }
  }
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

async function loadFullToolResult(message, tool) {
  if (!message?.id || !tool?.truncated || tool.loadingFull) return
  tool.loadingFull = true
  try {
    const list = await fetchMessageToolCalls(message.id)
    const full = Array.isArray(list)
      ? list.find((item) => Number(item.callIndex) === tool.callIndex)
      : null
    if (full) {
      tool.result = full.result ?? ''
      tool.truncated = false
      tool.status = full.status ?? tool.status
      tool.errorCode = full.errorCode || ''
      tool.elapsedMs = full.elapsedMs ?? tool.elapsedMs
    }
  } catch (e) {
    toast(e.message || '完整结果加载失败')
  } finally {
    tool.loadingFull = false
  }
}

function formatTime(value) {
  const date = parseDateTime(value)
  if (!date) return ''
  const now = new Date()
  const sameDay =
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate()
  const pad = (n) => String(n).padStart(2, '0')
  if (sameDay) {
    return `${pad(date.getHours())}:${pad(date.getMinutes())}`
  }
  return `${date.getMonth() + 1}/${date.getDate()}`
}

let stickToBottom = true
let scrollRafId = 0

function handleMessagesScroll() {
  const el = messagesRef.value
  if (!el) return
  stickToBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 48
}

function applyScrollToBottom() {
  const el = messagesRef.value
  if (el && stickToBottom) {
    el.scrollTop = el.scrollHeight
  }
}

async function scrollToBottom(force = false) {
  if (force) stickToBottom = true
  await nextTick()
  applyScrollToBottom()
}

/** 流式输出时按帧节流滚动；用户上滑查看历史时不再强行拉回底部 */
function scheduleScrollToBottom() {
  if (scrollRafId || !stickToBottom) return
  scrollRafId = requestAnimationFrame(async () => {
    scrollRafId = 0
    await nextTick()
    applyScrollToBottom()
  })
}

const SMOOTH_BASE_CPS = 55
const SMOOTH_CATCHUP_MS = 250

/** 避免截断 emoji 等代理对 */
function safeSliceLength(text, len) {
  if (len <= 0) return 0
  if (len >= text.length) return text.length
  const code = text.charCodeAt(len - 1)
  return code >= 0xd800 && code <= 0xdbff ? len + 1 : len
}

/**
 * 流式平滑渲染器：网络到达的 chunk 先入缓冲，由 rAF 按时间差匀速吐出显示。
 * 积压越多吐得越快，流结束时迅速追平，不会拖很长的尾巴。
 */
function createSmoothRenderer(onUpdate) {
  let target = ''
  let shown = 0
  let carry = 0
  let rafId = 0
  let lastTs = 0
  let idleResolvers = []

  function notifyUpdate() {
    onUpdate(target.slice(0, shown))
  }

  function resolveIdle() {
    if (!idleResolvers.length) return
    const list = idleResolvers
    idleResolvers = []
    list.forEach((resolve) => resolve())
  }

  function cancel() {
    if (rafId) {
      cancelAnimationFrame(rafId)
      rafId = 0
    }
    lastTs = 0
  }

  function step(ts) {
    rafId = 0
    if (shown >= target.length) {
      lastTs = 0
      resolveIdle()
      return
    }
    const dt = lastTs ? Math.min(Math.max(ts - lastTs, 0), 64) : 16
    lastTs = ts
    const backlog = target.length - shown
    const cps = Math.max(SMOOTH_BASE_CPS, (backlog / SMOOTH_CATCHUP_MS) * 1000)
    carry += (cps * dt) / 1000
    const stepLen = Math.min(Math.floor(carry), backlog)
    if (stepLen <= 0) {
      rafId = requestAnimationFrame(step)
      return
    }
    carry -= stepLen
    shown = safeSliceLength(target, shown + stepLen)
    notifyUpdate()
    if (shown >= target.length) {
      lastTs = 0
      resolveIdle()
      return
    }
    rafId = requestAnimationFrame(step)
  }

  function kick() {
    if (!rafId && shown < target.length) {
      lastTs = 0
      rafId = requestAnimationFrame(step)
    }
  }

  return {
    push(chunk) {
      if (!chunk) return
      target += chunk
      kick()
    },
    finish(finalText) {
      if (typeof finalText === 'string' && finalText) {
        target = finalText
        if (shown > target.length) {
          shown = target.length
          carry = 0
          notifyUpdate()
        }
      }
      if (shown >= target.length) {
        cancel()
        resolveIdle()
      } else {
        kick()
      }
    },
    flush() {
      cancel()
      if (shown !== target.length) {
        shown = target.length
        notifyUpdate()
      }
      resolveIdle()
    },
    idle() {
      if (shown >= target.length) return Promise.resolve()
      return new Promise((resolve) => idleResolvers.push(resolve))
    }
  }
}

async function loadBootstrap() {
  try {
    const data = await fetchBootstrap()
    bootstrap.value = {
      available: !!data?.available,
      presetQuestions: data?.presetQuestions || [],
      models: data?.models || []
    }
    if (
      selectedModelId.value &&
      !models.value.some((item) => String(item.id) === selectedModelId.value)
    ) {
      selectedModelId.value = ''
      localStorage.removeItem('aiModelId')
    }
  } catch (e) {
    loadError.value = e.message || 'AI 助理加载失败'
    bootstrap.value = { ...bootstrap.value, available: false }
  }
}

async function loadHistory() {
  try {
    const list = await fetchConversations()
    conversations.value = Array.isArray(list) ? list : []
  } catch {
    conversations.value = []
  }
}

async function loadProductContext() {
  if (!productId.value) {
    product.value = null
    return
  }
  try {
    product.value = await fetchProductDetail(productId.value)
  } catch {
    product.value = null
  }
}

async function openConversation(id) {
  if (!id || sending.value) return
  showHistory.value = false
  loading.value = true
  loadError.value = ''
  try {
    const list = await fetchConversationDetail(id)
    messages.value = (Array.isArray(list) ? list : []).map((item) => ({
      id: item.id,
      role: item.role === 'user' ? 'user' : 'assistant',
      content: item.content || '',
      reasoning: item.reasoningContent || '',
      reasoningOpen: false,
      toolCalls: normalizeToolCalls(item.toolCalls),
      toolsOpen: false,
      productId: item.productId,
      sources: normalizeSources(item.sources),
      pending: false,
      error: ''
    }))
    conversationId.value = id
    syncRouteConversation(id)
    await scrollToBottom(true)
  } catch (e) {
    toast(e.message || '会话加载失败')
  } finally {
    loading.value = false
  }
}

function syncRouteConversation(id) {
  const query = {}
  if (productId.value) query.productId = productId.value
  if (id) query.conversationId = String(id)
  router.replace({ path: '/ai', query }).catch(() => {})
}

function newChat() {
  if (sending.value) {
    abortController?.abort()
  }
  conversationId.value = null
  messages.value = []
  input.value = ''
  loadError.value = ''
  showHistory.value = false
  stickToBottom = true
  router.replace({ path: '/ai', query: productId.value ? { productId: productId.value } : {} }).catch(() => {})
}

async function removeConversation(item) {
  const name = item.title || '未命名会话'
  if (!window.confirm(`删除会话「${name}」？删除后不可恢复。`)) return
  try {
    await deleteConversation(item.id)
    if (String(conversationId.value) === String(item.id)) {
      newChat()
    }
    await loadHistory()
    toast('已删除')
  } catch (e) {
    toast(e.message || '删除失败')
  }
}

function stopGenerating() {
  abortController?.abort()
}

function handleModelChange() {
  if (selectedModelId.value) {
    localStorage.setItem('aiModelId', selectedModelId.value)
  } else {
    localStorage.removeItem('aiModelId')
  }
}

function handleSend() {
  if (!canSend.value) return
  const text = input.value.trim()
  input.value = ''
  sendMessage(text)
}

function handleKeydown(event) {
  // Enter 发送，Shift+Enter 换行；输入法组合期间不触发
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    handleSend()
  }
}

async function sendMessage(text) {
  if (!isLogin.value) {
    goLogin()
    return
  }
  const value = String(text || '').trim()
  if (!value || sending.value || !available.value) return

  showHistory.value = false
  messages.value.push({
    role: 'user',
    content: value,
    productId: productId.value || null
  })
  messages.value.push({ role: 'assistant', content: '', reasoning: '', reasoningOpen: true, toolCalls: [], toolsOpen: true, sources: [], pending: true, error: '', turnId: null })
  // 必须从 messages.value 里取出 reactive proxy 再修改；直接改 push 前的原始对象不会触发视图更新
  const message = messages.value[messages.value.length - 1]
  await runStream(message, value, productId.value || null)
}

/** 只有会话最后一轮且「首段输出前失败」才可重试：没有正文、思考或工具调用，且已拿到 turnId */
function canRetry(message, index) {
  return (
    index === messages.value.length - 1 &&
    message.role === 'assistant' &&
    !!message.error &&
    message.error !== '已停止生成' &&
    !!message.turnId &&
    !message.content &&
    !message.reasoning &&
    !(message.toolCalls && message.toolCalls.length)
  )
}

/** 重试失败轮次：复用同一轮，不新增用户气泡；自动模式由后端重新解析路由，手选模型用当前所选模型 */
async function retryMessage(index) {
  const message = messages.value[index]
  if (!message || !canRetry(message, index) || sending.value || !available.value) return
  const userMessage = messages.value[index - 1]
  const text = userMessage && userMessage.role === 'user' ? userMessage.content : ''
  if (!text) return
  await runStream(message, text, userMessage.productId || null, message.turnId)
}

async function runStream(message, text, msgProductId, retryTurnId) {
  message.pending = true
  message.error = ''
  message.content = ''
  message.reasoning = ''
  message.reasoningOpen = true
  message.toolCalls = []
  message.toolsOpen = true
  message.sources = []

  const contentRenderer = createSmoothRenderer((value) => {
    message.content = value
    scheduleScrollToBottom()
  })
  const reasoningRenderer = createSmoothRenderer((value) => {
    message.reasoning = value
    scheduleScrollToBottom()
  })

  sending.value = true
  const controller = new AbortController()
  abortController = controller
  controller.signal.addEventListener(
    'abort',
    () => {
      // 中断时不再播放动画，立即显示已收到的内容
      contentRenderer.flush()
      reasoningRenderer.flush()
    },
    { once: true }
  )
  let doneReceived = false
  let errorMessage = ''
  let aborted = false

  scrollToBottom(true)

  try {
    await streamChat(
      {
        conversationId: conversationId.value || undefined,
        text,
        productId: msgProductId ? msgProductId : undefined,
        modelId: selectedModelId.value ? Number(selectedModelId.value) : undefined,
        retryTurnId: retryTurnId || undefined
      },
      {
        onMeta: (data) => {
          if (data?.conversationId) {
            conversationId.value = data.conversationId
            syncRouteConversation(data.conversationId)
          }
          if (data?.turnId) {
            message.turnId = data.turnId
          }
        },
        onDelta: (chunk) => {
          contentRenderer.push(chunk)
        },
        onReasoningDelta: (chunk) => {
          reasoningRenderer.push(chunk)
          message.reasoningOpen = true
        },
        onToolCall: (data) => {
          upsertToolCall(message, data, { status: null, errorCode: '', elapsedMs: null, result: '', truncated: false })
          message.toolsOpen = true
          scheduleScrollToBottom()
        },
        onToolResult: (data) => {
          upsertToolCall(message, data)
          scheduleScrollToBottom()
        },
        onSources: (sources) => {
          message.sources = normalizeSources(sources)
          scheduleScrollToBottom()
        },
        onDone: (answer, messageId) => {
          doneReceived = true
          contentRenderer.finish(answer)
          if (messageId) {
            message.id = messageId
          }
        },
        onError: (msg) => {
          errorMessage = msg || 'AI 服务暂不可用'
        }
      },
      { signal: controller.signal }
    )
  } catch (e) {
    if (e?.name === 'AbortError') {
      aborted = true
    } else {
      errorMessage = e?.message || 'AI 服务暂不可用'
      if (errorMessage) toast(errorMessage)
    }
  } finally {
    if (doneReceived && !aborted && !errorMessage) {
      // 等平滑输出播完再收尾，保证可再次输入时正文已经完整显示
      await Promise.all([contentRenderer.idle(), reasoningRenderer.idle()])
    } else {
      // 中断 / 失败不继续播放动画，立即显示已收到的内容
      contentRenderer.flush()
      reasoningRenderer.flush()
    }
    message.pending = false
    if (aborted) {
      message.error = '已停止生成'
    } else if (errorMessage) {
      message.error = errorMessage
    } else if (!doneReceived) {
      message.error = '连接中断，请重试'
    }
    if (abortController === controller) {
      abortController = null
    }
    sending.value = false
    scheduleScrollToBottom()
    loadHistory()
  }
}



function goLogin() {
  router.push({ path: '/login', query: { redirect: route.fullPath } })
}

function resetState() {
  abortController?.abort()
  abortController = null
  sending.value = false
  conversationId.value = null
  messages.value = []
  conversations.value = []
  input.value = ''
  loadError.value = ''
  showHistory.value = false
  loading.value = false
  stickToBottom = true
}

async function retryLoad() {
  if (!isLogin.value) {
    loading.value = false
    loadError.value = ''
    return
  }
  loading.value = true
  loadError.value = ''
  await loadBootstrap()
  loadHistory()
  loadProductContext()
  loading.value = false
}

async function initPage() {
  await retryLoad()
  const queryId = route.query.conversationId
  if (isLogin.value && !loadError.value && typeof queryId === 'string' && queryId) {
    await openConversation(queryId)
  }
  scrollToBottom(true)
}

onMounted(initPage)

watch(isLogin, (loggedIn) => {
  if (loggedIn) {
    initPage()
  } else {
    resetState()
  }
})

onBeforeUnmount(() => {
  abortController?.abort()
  if (scrollRafId) {
    cancelAnimationFrame(scrollRafId)
    scrollRafId = 0
  }
})
</script>

<template>
  <div class="ai-page">
    <header class="ai-header">
      <div class="title-box">
        <span class="kicker">AI ASSISTANT</span>
        <h1>AI 购物助理</h1>
      </div>
      <div v-if="isLogin" class="header-actions">
        <button class="header-btn" type="button" :disabled="sending" @click="newChat">新对话</button>
        <button class="header-btn" type="button" @click="showHistory = true">记录</button>
      </div>
    </header>

    <div v-if="isLogin" class="model-bar">
      <span class="model-label">模型</span>
      <select
        v-model="selectedModelId"
        class="model-select"
        :disabled="sending || models.length === 0"
        @change="handleModelChange"
      >
        <option value="">默认（跟随场景路由）</option>
        <option v-for="item in models" :key="item.id" :value="String(item.id)">
          {{ item.displayName }} · {{ formatTokens(item.contextWindowTokens) }} 上下文
        </option>
      </select>
    </div>

    <router-link
      v-if="productId"
      class="product-chip"
      :to="`/product/${productId}`"
    >
      <span class="chip-tag">当前商品</span>
      <span class="chip-name">
        <template v-if="product">
          {{ product.productName }} · ¥{{ formatPrice(product.price) }}
        </template>
        <template v-else>商品 #{{ productId }}</template>
      </span>
      <span class="chip-arrow">→</span>
    </router-link>

    <section ref="messagesRef" class="messages" @scroll.passive="handleMessagesScroll">
      <div v-if="!isLogin" class="state-card small">
        <p class="state-title">登录后使用 AI 助理</p>
        <p class="state-desc">登录后可以查看订单、咨询专属购物建议。</p>
        <button class="state-action" type="button" @click="goLogin">去登录</button>
      </div>

      <div v-else-if="loading" class="state-card small">
        <p class="state-desc">加载中…</p>
      </div>

      <div v-else-if="loadError" class="state-card small">
        <p class="state-title">AI 助理加载失败</p>
        <p class="state-desc">{{ loadError }}</p>
        <button class="state-action" type="button" @click="retryLoad">
          重新加载
        </button>
      </div>

      <div v-else-if="!available" class="state-card small">
        <p class="state-title">AI 助理暂不可用</p>
        <p class="state-desc">平台还没有配置可用的模型服务，稍后再来看看吧。</p>
      </div>

      <template v-else-if="messages.length === 0">
        <div class="welcome">
          <div class="welcome-mark">AI</div>
          <h2>有什么想了解的？</h2>
          <p>
            <template v-if="productId">可以问我这件商品的卖点介绍、是否上架有货，或平台售后政策。</template>
            <template v-else>商品怎么选、活动怎么参加、我的订单到哪了，都可以直接问我。</template>
          </p>
          <div v-if="presetQuestions.length" class="presets">
            <button
              v-for="question in presetQuestions"
              :key="question"
              class="preset"
              type="button"
              @click="sendMessage(question)"
            >
              {{ question }}
            </button>
          </div>
        </div>
      </template>

      <template v-else>
        <div
          v-for="(message, index) in messages"
          :key="index"
          class="bubble-row"
          :class="message.role"
        >
          <div
            v-if="message.role === 'assistant' && message.reasoning"
            class="reasoning"
          >
            <button
              class="fold-head"
              type="button"
              @click="message.reasoningOpen = !message.reasoningOpen"
            >
              <span class="fold-tag">思考过程</span>
              <span class="fold-action">{{ message.reasoningOpen ? '收起' : '展开' }}</span>
            </button>
            <pre v-if="message.reasoningOpen" class="reasoning-body">{{ message.reasoning }}</pre>
          </div>
          <div
            v-if="message.role === 'assistant' && message.toolCalls && message.toolCalls.length"
            class="tool-steps"
          >
            <button
              class="fold-head"
              type="button"
              @click="message.toolsOpen = !message.toolsOpen"
            >
              <span class="fold-tag">工具调用</span>
              <span class="tool-count">{{ message.toolCalls.length }} 步</span>
              <span class="fold-action">{{ message.toolsOpen ? '收起' : '展开' }}</span>
            </button>
            <ul v-if="message.toolsOpen" class="tool-list">
              <li
                v-for="tool in message.toolCalls"
                :key="tool.callIndex"
                class="tool-item"
              >
                <div class="tool-head">
                  <span class="tool-name">{{ tool.toolName }}</span>
                  <span class="tool-status" :class="'status-' + (tool.status ?? 'running')">
                    {{ toolStatusText(tool) }}
                  </span>
                  <span
                    v-if="tool.elapsedMs !== null && tool.elapsedMs !== undefined"
                    class="tool-time"
                  >
                    {{ tool.elapsedMs }} ms
                  </span>
                </div>
                <div v-if="tool.arguments" class="tool-section">
                  <span class="tool-section-label">入参</span>
                  <pre class="tool-json">{{ prettyJson(tool.arguments) }}</pre>
                </div>
                <div v-if="tool.result || tool.errorCode" class="tool-section">
                  <span class="tool-section-label">{{ tool.status === 1 ? '结果' : '错误' }}</span>
                  <pre class="tool-json">{{ prettyJson(tool.result || tool.errorCode) }}</pre>
                  <button
                    v-if="tool.truncated && message.id"
                    class="tool-expand"
                    type="button"
                    :disabled="tool.loadingFull"
                    @click="loadFullToolResult(message, tool)"
                  >
                    {{ tool.loadingFull ? '加载中…' : '查看完整结果' }}
                  </button>
                  <span v-else-if="tool.truncated" class="tool-truncated">
                    结果已截断，重新打开会话可查看完整结果
                  </span>
                </div>
              </li>
            </ul>
          </div>
          <div
            v-if="message.role === 'user' || message.content || (!message.reasoning && !(message.toolCalls && message.toolCalls.length))"
            class="bubble"
            :class="{ error: message.error, pending: message.pending }"
          >
            <template v-if="message.role === 'assistant' && message.pending && !message.content">
              <span class="typing">正在思考<span>.</span><span>.</span><span>.</span></span>
            </template>
            <template v-else>{{ message.content }}</template>
            <span v-if="message.role === 'assistant' && message.pending && message.content" class="cursor" />
          </div>
          <div v-if="message.role === 'assistant' && message.sources && message.sources.length" class="sources">
            <div class="sources-head">
              <span class="sources-tag">参考来源</span>
              <span class="sources-count">{{ message.sources.length }} 条</span>
            </div>
            <ol class="source-list">
              <li v-for="(source, sourceIndex) in message.sources" :key="sourceIndex" class="source-item">
                <span class="source-index">{{ source.index ?? sourceIndex + 1 }}</span>
                <div class="source-body">
                  <p class="source-title">{{ source.title || '未命名资料' }}</p>
                  <p v-if="source.sectionPath" class="source-path">{{ source.sectionPath }}</p>
                  <p v-if="source.snippet" class="source-snippet">{{ source.snippet }}</p>
                </div>
              </li>
            </ol>
          </div>
          <p v-if="message.error" class="bubble-error">{{ message.error }}</p>
          <button
            v-if="canRetry(message, index)"
            type="button"
            class="retry-btn"
            :disabled="sending"
            @click="retryMessage(index)"
          >
            重试
          </button>
        </div>
      </template>
    </section>

    <footer v-if="isLogin" class="composer">
      <textarea
        v-model="input"
        rows="1"
        maxlength="4000"
        :disabled="!available || sending"
        placeholder="输入你的问题，Enter 发送，Shift+Enter 换行"
        @keydown="handleKeydown"
      />
      <button v-if="sending" class="action-btn stop" type="button" @click="stopGenerating">停止</button>
      <button v-else class="action-btn send" type="button" :disabled="!canSend" @click="handleSend">发送</button>
    </footer>

    <div v-if="isLogin && showHistory" class="history-mask" @click.self="showHistory = false">
      <aside class="history-panel">
        <div class="history-head">
          <span>历史会话</span>
          <button type="button" aria-label="关闭" @click="showHistory = false">×</button>
        </div>
        <div v-if="conversations.length === 0" class="history-empty">还没有历史会话</div>
        <ul v-else class="history-list">
          <li
            v-for="item in conversations"
            :key="item.id"
            class="history-item"
            :class="{ active: String(conversationId) === String(item.id) }"
          >
            <button class="history-main" type="button" @click="openConversation(item.id)">
              <span class="history-title">{{ item.title || '未命名会话' }}</span>
              <span class="history-meta">
                {{ item.turnCount || 0 }} 轮 · {{ formatTime(item.lastMessageAt || item.createTime) }}
              </span>
            </button>
            <button class="history-del" type="button" aria-label="删除会话" @click="removeConversation(item)">
              删除
            </button>
          </li>
        </ul>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.ai-page {
  position: relative;
  height: calc(100dvh - var(--tabbar-height) - env(safe-area-inset-bottom, 0px) - 28px);
  min-height: 480px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.ai-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: calc(env(safe-area-inset-top, 0px) + 12px) 16px 10px;
  background: var(--paper);
  border-bottom: 1px solid var(--line);
}

.title-box {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.kicker {
  font-size: 8.5px;
  font-weight: 800;
  letter-spacing: 0.22em;
  color: var(--tomato);
}

.title-box h1 {
  margin: 0;
  font-family: var(--display);
  font-size: 18px;
  font-weight: 900;
  letter-spacing: 0.04em;
  line-height: 1.1;
}

.header-actions {
  margin-left: auto;
  display: flex;
  gap: 6px;
}

.header-btn {
  padding: 6px 10px;
  border-radius: 999px;
  border: 1px solid var(--line);
  background: var(--card);
  font-size: 10.5px;
  font-weight: 700;
  color: var(--ink-soft);
}

.header-btn:disabled {
  opacity: 0.45;
}

.model-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  background: var(--paper);
  border-bottom: 1px solid var(--line);
}

.model-label {
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 0.12em;
  color: var(--muted);
  white-space: nowrap;
}

.model-select {
  flex: 1;
  min-width: 0;
  height: 30px;
  padding: 0 8px;
  border-radius: 999px;
  border: 1px solid var(--line);
  background: var(--card);
  font-size: 11.5px;
  font-weight: 700;
  color: var(--ink);
  outline: none;
}

.product-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 8px 16px 0;
  padding: 8px 12px;
  border-radius: 12px;
  background: rgba(216, 163, 63, 0.14);
  border: 1px solid rgba(216, 163, 63, 0.3);
  font-size: 11px;
}

.chip-tag {
  flex: none;
  padding: 2px 6px;
  border-radius: 999px;
  background: var(--gold);
  color: #fff;
  font-size: 9px;
  font-weight: 800;
}

.chip-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 700;
}

.chip-arrow {
  color: var(--muted);
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding: 14px 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.messages .state-card.small {
  margin: 18px 0 0;
}

.welcome {
  margin: auto 0;
  padding: 22px 18px;
  border-radius: var(--radius);
  background: var(--card);
  border: 1px solid var(--line);
  text-align: center;
  animation: rise 0.4s ease both;
}

.welcome-mark {
  width: 46px;
  height: 46px;
  margin: 0 auto 10px;
  display: grid;
  place-items: center;
  border-radius: 16px;
  background: linear-gradient(135deg, #ec7040, #c53f1d);
  color: #fff5e7;
  font-family: var(--display);
  font-size: 18px;
  font-weight: 900;
}

.welcome h2 {
  margin: 0;
  font-family: var(--display);
  font-size: 20px;
  font-weight: 900;
}

.welcome p {
  margin: 6px 0 0;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--muted);
}

.presets {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.preset {
  padding: 10px 12px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: var(--paper);
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--ink-soft);
  text-align: left;
}

.bubble-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 88%;
}

.bubble-row.user {
  align-self: flex-end;
  align-items: flex-end;
}

.bubble-row.assistant {
  align-self: flex-start;
  align-items: flex-start;
  width: 100%;
}

.bubble {
  padding: 10px 13px;
  border-radius: 16px;
  font-size: 12.5px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.bubble-row.user .bubble {
  background: linear-gradient(132deg, #ec7040, #c53f1d);
  color: #fff5e7;
  border-bottom-right-radius: 4px;
}

.bubble-row.assistant .bubble {
  background: var(--card);
  border: 1px solid var(--line);
  border-bottom-left-radius: 4px;
  box-shadow: 0 6px 16px rgba(27, 42, 35, 0.05);
}

.bubble.pending {
  color: var(--muted);
}

.bubble.error {
  border-color: rgba(228, 87, 46, 0.35);
}

.bubble-error {
  margin: 0;
  font-size: 10px;
  color: var(--tomato-deep);
}

.retry-btn {
  align-self: flex-start;
  padding: 4px 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--card);
  color: var(--ink);
  font-size: 11px;
  cursor: pointer;
}

.retry-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.reasoning,
.tool-steps {
  width: 100%;
  border-radius: 12px;
  border: 1px dashed var(--line);
  background: var(--card);
  overflow: hidden;
}

.reasoning {
  background: rgba(27, 42, 35, 0.03);
}

.fold-head {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 10px;
  background: transparent;
  text-align: left;
}

.fold-tag {
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(27, 42, 35, 0.08);
  color: var(--ink-soft);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.05em;
}

.fold-action,
.tool-count {
  margin-left: auto;
  font-size: 9.5px;
  color: var(--muted);
}

.tool-count {
  margin-left: 0;
}

.reasoning-body {
  margin: 0;
  padding: 0 10px 9px;
  max-height: 180px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 10.5px;
  line-height: 1.65;
  color: var(--muted);
}

.tool-list {
  margin: 0;
  padding: 0 10px 9px;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.tool-item {
  padding: 7px 8px;
  border-radius: 10px;
  background: var(--paper);
  border: 1px solid var(--line);
}

.tool-head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.tool-name {
  font-size: 11px;
  font-weight: 800;
  color: var(--ink);
  word-break: break-all;
}

.tool-status {
  padding: 1px 5px;
  border-radius: 999px;
  font-size: 9px;
  font-weight: 800;
  background: rgba(216, 163, 63, 0.18);
  color: var(--gold);
}

.tool-status.status-1 {
  background: rgba(57, 138, 96, 0.14);
  color: #2f7d57;
}

.tool-status.status-0 {
  background: rgba(228, 87, 46, 0.14);
  color: var(--tomato-deep);
}

.tool-status.status-2 {
  background: rgba(228, 87, 46, 0.2);
  color: var(--tomato-deep);
}

.tool-time {
  font-size: 9px;
  color: var(--muted);
}

.tool-section {
  margin-top: 5px;
}

.tool-section-label {
  display: block;
  margin-bottom: 2px;
  font-size: 9px;
  font-weight: 700;
  color: var(--muted);
}

.tool-json {
  margin: 0;
  padding: 6px 7px;
  max-height: 140px;
  overflow: auto;
  border-radius: 7px;
  background: rgba(27, 42, 35, 0.04);
  white-space: pre-wrap;
  word-break: break-word;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 9.5px;
  line-height: 1.55;
  color: var(--ink-soft);
}

.tool-expand {
  margin-top: 4px;
  padding: 3px 8px;
  border-radius: 999px;
  border: 1px solid var(--line);
  background: var(--card);
  font-size: 9.5px;
  font-weight: 700;
  color: var(--ink-soft);
}

.tool-expand:disabled {
  opacity: 0.5;
}

.tool-truncated {
  display: block;
  margin-top: 3px;
  font-size: 9px;
  color: var(--muted);
}

.sources {
  width: 100%;
  padding: 9px 11px;
  border-radius: 12px;
  border: 1px dashed var(--line);
  background: rgba(216, 163, 63, 0.07);
}

.sources-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
}

.sources-tag {
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(216, 163, 63, 0.22);
  color: var(--gold);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.06em;
}

.sources-count {
  font-size: 9.5px;
  color: var(--muted);
}

.source-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.source-item {
  display: flex;
  gap: 7px;
  min-width: 0;
}

.source-index {
  flex: none;
  width: 15px;
  height: 15px;
  margin-top: 1px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--card);
  border: 1px solid var(--line);
  font-size: 9px;
  font-weight: 800;
  color: var(--ink-soft);
}

.source-body {
  flex: 1;
  min-width: 0;
}

.source-title {
  margin: 0;
  font-size: 11px;
  font-weight: 700;
  line-height: 1.5;
  color: var(--ink);
  word-break: break-word;
}

.source-path {
  margin: 1px 0 0;
  font-size: 9.5px;
  line-height: 1.5;
  color: var(--muted);
  word-break: break-word;
}

.source-snippet {
  margin: 2px 0 0;
  font-size: 10px;
  line-height: 1.6;
  color: var(--ink-soft);
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.typing span {
  animation: blink 1.2s infinite;
}

.typing span:nth-child(2) {
  animation-delay: 0.2s;
}

.typing span:nth-child(3) {
  animation-delay: 0.4s;
}

.cursor {
  display: inline-block;
  width: 2px;
  height: 12px;
  margin-left: 2px;
  vertical-align: -2px;
  background: var(--tomato);
  animation: blink 1s infinite;
}

@keyframes blink {
  0%,
  100% {
    opacity: 0.25;
  }
  50% {
    opacity: 1;
  }
}

.composer {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom, 0px));
  background: rgba(255, 252, 246, 0.96);
  border-top: 1px solid var(--line);
}

.composer textarea {
  flex: 1;
  min-height: 42px;
  max-height: 110px;
  padding: 10px 12px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--paper);
  font-family: inherit;
  font-size: 12.5px;
  line-height: 1.5;
  color: var(--ink);
  resize: none;
  outline: none;
}

.composer textarea:disabled {
  opacity: 0.6;
}

.action-btn {
  flex: none;
  height: 42px;
  padding: 0 16px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 800;
  letter-spacing: 0.06em;
}

.action-btn.send {
  background: linear-gradient(132deg, #ec7040, #c53f1d);
  color: #fff5e7;
}

.action-btn.send:disabled {
  opacity: 0.45;
}

.action-btn.stop {
  border: 1px solid var(--line);
  background: var(--card);
  color: var(--ink-soft);
}

.history-mask {
  position: absolute;
  inset: 0;
  z-index: 50;
  display: flex;
  justify-content: flex-end;
  background: rgba(14, 26, 21, 0.35);
}

.history-panel {
  width: 84%;
  max-width: 360px;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--paper);
  box-shadow: -12px 0 30px rgba(0, 0, 0, 0.18);
  animation: slideIn 0.22s ease both;
}

@keyframes slideIn {
  from {
    transform: translateX(100%);
  }
  to {
    transform: translateX(0);
  }
}

.history-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: calc(env(safe-area-inset-top, 0px) + 14px) 16px 12px;
  border-bottom: 1px solid var(--line);
  font-family: var(--display);
  font-size: 16px;
  font-weight: 900;
}

.history-head button {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 1px solid var(--line);
  background: var(--card);
  font-size: 16px;
  line-height: 1;
}

.history-empty {
  padding: 28px 16px;
  text-align: center;
  font-size: 11.5px;
  color: var(--muted);
}

.history-list {
  margin: 0;
  padding: 10px 12px;
  list-style: none;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.history-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--card);
}

.history-item.active {
  border-color: rgba(228, 87, 46, 0.45);
  background: #fff4ea;
}

.history-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
  text-align: left;
}

.history-title {
  font-size: 12px;
  font-weight: 700;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.history-meta {
  font-size: 9.5px;
  color: var(--muted);
}

.history-del {
  flex: none;
  font-size: 10.5px;
  font-weight: 700;
  color: var(--tomato-deep);
}
</style>