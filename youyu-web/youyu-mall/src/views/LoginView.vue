<script setup>
import { reactive, ref, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { auth } from '@/store/auth'
import { sendSmsCode } from '@/api/mall'
import { toast } from '@/utils/toast'
import PageHeader from '@/components/PageHeader.vue'

const route = useRoute()
const router = useRouter()

const mode = ref('login')
const submitting = ref(false)
const sending = ref(false)
const error = ref('')

const loginForm = reactive({ username: '', password: '' })
const phoneForm = reactive({ phone: '', code: '' })
const registerForm = reactive({
  username: '',
  nickname: '',
  password: '',
  confirm: '',
  phone: ''
})

/** 重发倒计时（秒）：发送成功用后端返回的冷却时长，被 429 挡住时用响应里的剩余秒数 */
const countdown = ref(0)
let countdownTimer = null

function startCountdown(seconds) {
  countdown.value = Math.max(1, Number(seconds) || 60)
  if (countdownTimer) {
    clearInterval(countdownTimer)
  }
  countdownTimer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0) {
      clearInterval(countdownTimer)
      countdownTimer = null
    }
  }, 1000)
}

onUnmounted(() => {
  if (countdownTimer) {
    clearInterval(countdownTimer)
  }
})

function switchMode(next) {
  mode.value = next
  error.value = ''
}

function redirectAfterLogin() {
  const target = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  router.replace(target.startsWith('/') ? target : '/')
}

async function submitLogin() {
  error.value = ''
  if (!loginForm.username.trim() || !loginForm.password) {
    error.value = '请填写用户名和密码'
    return
  }
  submitting.value = true
  try {
    await auth.login(loginForm.username.trim(), loginForm.password)
    toast('登录成功')
    redirectAfterLogin()
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    submitting.value = false
  }
}

async function sendCode() {
  error.value = ''
  const phone = phoneForm.phone.trim()
  if (!/^1\d{10}$/.test(phone)) {
    error.value = '请输入正确的手机号'
    return
  }
  sending.value = true
  try {
    const data = await sendSmsCode(phone)
    // 成功也立刻开始倒计时，不用等下一次被挡
    startCountdown(data?.resendAfterSeconds ?? 60)
    toast('验证码已发送，可在服务端日志中查看（Mock 网关）')
  } catch (e) {
    // 429：后端把剩余秒数放在 ext 里，直接用它锁按钮，不用自己猜
    if (e.bizCode === '429' && e.bizExt?.retryAfterSeconds) {
      startCountdown(e.bizExt.retryAfterSeconds)
    }
    error.value = e.message || '发送失败'
  } finally {
    sending.value = false
  }
}

async function submitPhoneLogin() {
  error.value = ''
  const phone = phoneForm.phone.trim()
  if (!/^1\d{10}$/.test(phone)) {
    error.value = '请输入正确的手机号'
    return
  }
  if (!phoneForm.code.trim()) {
    error.value = '请输入验证码'
    return
  }
  submitting.value = true
  try {
    await auth.loginByPhone(phone, phoneForm.code.trim())
    toast('登录成功')
    redirectAfterLogin()
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    submitting.value = false
  }
}

async function submitRegister() {
  error.value = ''
  const username = registerForm.username.trim()
  if (username.length < 3) {
    error.value = '用户名至少 3 个字符'
    return
  }
  if (registerForm.password.length < 8) {
    error.value = '密码至少 8 个字符'
    return
  }
  if (registerForm.password !== registerForm.confirm) {
    error.value = '两次输入的密码不一致'
    return
  }

  submitting.value = true
  try {
    const payload = {
      username,
      nickname: registerForm.nickname.trim() || username,
      password: registerForm.password
    }
    if (registerForm.phone.trim()) {
      payload.phone = registerForm.phone.trim()
    }
    await auth.register(payload)
    toast('注册成功，正在登录')
    await auth.login(username, registerForm.password)
    redirectAfterLogin()
  } catch (e) {
    error.value = e.message || '注册失败'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login">
    <PageHeader title="账号" kicker="ACCOUNT" />

    <section class="intro">
      <h2>{{ mode === 'register' ? '创建顾客账号' : '欢迎回来' }}</h2>
      <p>
        {{ mode === 'register'
          ? '注册后可直接体验普通下单与秒杀支付。'
          : '登录后可下单、参与秒杀并查看订单状态。' }}
      </p>
    </section>

    <div class="tabs">
      <button type="button" :class="{ active: mode === 'login' }" @click="switchMode('login')">
        密码登录
      </button>
      <button type="button" :class="{ active: mode === 'phone' }" @click="switchMode('phone')">
        验证码登录
      </button>
      <button type="button" :class="{ active: mode === 'register' }" @click="switchMode('register')">
        注册
      </button>
    </div>

    <form v-if="mode === 'phone'" class="form" @submit.prevent="submitPhoneLogin">
      <label class="field">
        <span>手机号</span>
        <input v-model="phoneForm.phone" type="tel" autocomplete="tel" placeholder="请输入手机号" />
      </label>
      <div class="code-row">
        <label class="field">
          <span>验证码</span>
          <input
            v-model="phoneForm.code"
            type="text"
            inputmode="numeric"
            autocomplete="one-time-code"
            placeholder="6 位数字"
          />
        </label>
        <button class="send-code" type="button" :disabled="sending || countdown > 0" @click="sendCode">
          {{ countdown > 0 ? `${countdown}s` : sending ? '发送中…' : '获取验证码' }}
        </button>
      </div>
      <p v-if="error" class="error">{{ error }}</p>
      <button class="primary" type="submit" :disabled="submitting">
        {{ submitting ? '登录中…' : '登录' }}
      </button>
    </form>

    <form v-else-if="mode === 'login'" class="form" @submit.prevent="submitLogin">
      <label class="field">
        <span>用户名</span>
        <input v-model="loginForm.username" type="text" autocomplete="username" placeholder="请输入用户名" />
      </label>
      <label class="field">
        <span>密码</span>
        <input
          v-model="loginForm.password"
          type="password"
          autocomplete="current-password"
          placeholder="请输入密码"
        />
      </label>
      <p v-if="error" class="error">{{ error }}</p>
      <button class="primary" type="submit" :disabled="submitting">
        {{ submitting ? '登录中…' : '登录' }}
      </button>
    </form>

    <form v-else class="form" @submit.prevent="submitRegister">
      <label class="field">
        <span>用户名</span>
        <input v-model="registerForm.username" type="text" autocomplete="username" placeholder="3-50 个字符" />
      </label>
      <label class="field">
        <span>昵称</span>
        <input v-model="registerForm.nickname" type="text" placeholder="选填，默认同用户名" />
      </label>
      <label class="field">
        <span>手机号</span>
        <input v-model="registerForm.phone" type="tel" placeholder="选填" />
      </label>
      <label class="field">
        <span>密码</span>
        <input v-model="registerForm.password" type="password" autocomplete="new-password" placeholder="至少 8 个字符" />
      </label>
      <label class="field">
        <span>确认密码</span>
        <input v-model="registerForm.confirm" type="password" autocomplete="new-password" placeholder="再次输入密码" />
      </label>
      <p v-if="error" class="error">{{ error }}</p>
      <button class="primary" type="submit" :disabled="submitting">
        {{ submitting ? '提交中…' : '注册并登录' }}
      </button>
    </form>
  </div>
</template>

<style scoped>
.login {
  min-height: 100vh;
  padding-bottom: 40px;
}

.intro {
  padding: 12px 22px 4px;
}

.intro h2 {
  margin: 0;
  font-family: var(--display);
  font-size: 26px;
  font-weight: 900;
  letter-spacing: 0.04em;
}

.intro p {
  margin: 8px 0 0;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--muted);
}

.tabs {
  display: flex;
  gap: 8px;
  margin: 20px 18px 0;
  padding: 5px;
  border-radius: 999px;
  background: var(--paper-deep);
}

.tabs button {
  flex: 1;
  padding: 9px 0;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 700;
  color: var(--muted);
}

.tabs button.active {
  background: var(--card);
  color: var(--ink);
  box-shadow: 0 4px 12px rgba(27, 42, 35, 0.08);
}

.form {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field span {
  font-size: 10.5px;
  font-weight: 700;
  color: var(--ink-soft);
  letter-spacing: 0.06em;
}

.field input {
  height: 44px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--card);
  font-size: 13px;
  outline: none;
  transition: border-color 0.2s ease;
}

.field input:focus {
  border-color: var(--tomato);
}

/* 验证码行：输入框占满，右侧「获取验证码／倒计时」按钮固定宽度 */
.code-row {
  display: flex;
  gap: 10px;
  align-items: flex-end;
}

.code-row .field {
  flex: 1;
  min-width: 0;
}

.send-code {
  height: 44px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--card);
  font-size: 12px;
  font-weight: 700;
  color: var(--ink);
  white-space: nowrap;
}

.send-code:disabled {
  color: var(--muted);
  background: var(--paper-deep);
  cursor: not-allowed;
}

.error {
  margin: 2px 0 0;
  font-size: 11px;
  color: var(--tomato-deep);
}

.primary {
  margin-top: 6px;
  height: 46px;
  border-radius: 999px;
  background: var(--ink);
  color: #fff5e7;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.primary:disabled {
  opacity: 0.6;
}
</style>
