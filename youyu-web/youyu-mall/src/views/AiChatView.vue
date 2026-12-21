<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  deleteConversation,
  fetchBootstrap,
  fetchConversationDetail,
  fetchConversations,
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

async function scrollToBottom() {
  await nextTick()
  const el = messagesRef.value
  if (el) {
    el.scrollTop = el.scrollHeight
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
      role: item.role === 'user' ? 'user' : 'assistant',
      content: item.content || '',
      productId: item.productId,
      sources: normalizeSources(item.sources),
      pending: false,
      error: ''
    }))
    conversationId.value = id
    syncRouteConversation(id)
    await scrollToBottom()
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
  messages.value.push({ role: 'assistant', content: '', sources: [], pending: true, error: '' })
  const index = messages.value.length - 1

  sending.value = true
  const controller = new AbortController()
  abortController = controller
  let doneReceived = false
  let errorMessage = ''
  let aborted = false

  scrollToBottom()

  try {
    await streamChat(
      {
        conversationId: conversationId.value || undefined,
        text: value,
        productId: productId.value ? productId.value : undefined,
        modelId: selectedModelId.value ? Number(selectedModelId.value) : undefined
      },
      {
        onMeta: (data) => {
          if (data?.conversationId) {
            conversationId.value = data.conversationId
            syncRouteConversation(data.conversationId)
          }
        },
        onDelta: (chunk) => {
          const message = messages.value[index]
          if (message) {
            message.content += chunk
          }
          scrollToBottom()
        },
        onSources: (sources) => {
          const message = messages.value[index]
          if (message) {
            message.sources = normalizeSources(sources)
          }
        },
        onDone: (answer) => {
          doneReceived = true
          const message = messages.value[index]
          if (message && answer) {
            message.content = answer
          }
        },
        onError: (message) => {
          errorMessage = message || 'AI 服务暂不可用'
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
    const message = messages.value[index]
    if (message) {
      message.pending = false
      if (aborted) {
        message.error = '已停止生成'
      } else if (errorMessage) {
        message.error = errorMessage
      } else if (!doneReceived) {
        message.error = '连接中断，请重试'
      }
    }
    if (abortController === controller) {
      abortController = null
    }
    sending.value = false
    scrollToBottom()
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
  scrollToBottom()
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

    <section ref="messagesRef" class="messages">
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
            <template v-if="productId">可以问我这件商品的规格、适用场景和选购建议。</template>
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
          <div class="bubble" :class="{ error: message.error, pending: message.pending }">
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