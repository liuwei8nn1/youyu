<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { auth } from '@/store/auth'
import { fetchAddresses } from '@/api/mall'
import PageHeader from '@/components/PageHeader.vue'

const router = useRouter()
const addresses = ref([])
const loadingAddress = ref(false)

const defaultAddress = computed(
  () => addresses.value.find((item) => Number(item.isDefault) === 1) || null
)

async function loadAddress() {
  if (!auth.isLogin()) {
    addresses.value = []
    return
  }
  loadingAddress.value = true
  try {
    addresses.value = await fetchAddresses()
  } catch (e) {
    addresses.value = []
  } finally {
    loadingAddress.value = false
  }
}

async function logout() {
  await auth.logout()
  addresses.value = []
  router.replace('/')
}

onMounted(loadAddress)
</script>

<template>
  <div class="profile">
    <PageHeader title="我的" kicker="PROFILE" />

    <section v-if="auth.isLogin()" class="user-card">
      <div class="avatar">{{ (auth.username || 'Y').slice(0, 1).toUpperCase() }}</div>
      <div class="user-main">
        <h2>{{ auth.username }}</h2>
        <p>顾客账号 · ID {{ auth.userId }}</p>
      </div>
    </section>

    <section v-else class="guest-card">
      <h2>还没有登录</h2>
      <p>登录后可下单、参与秒杀，并查看订单支付结果。</p>
      <button class="primary" type="button" @click="router.push('/login')">去登录 / 注册</button>
    </section>

    <section v-if="auth.isLogin()" class="cells">
      <router-link to="/address" class="cell">
        <div>
          <span class="cell-title">默认收货地址</span>
          <span class="cell-desc">
            <template v-if="loadingAddress">加载中…</template>
            <template v-else-if="defaultAddress">
              {{ defaultAddress.receiverName }} · {{ defaultAddress.detailAddress }}
            </template>
            <template v-else>未设置，点此添加</template>
          </span>
        </div>
        <span class="arrow">→</span>
      </router-link>

      <router-link to="/ai" class="cell">
        <div>
          <span class="cell-title">AI 购物助理</span>
          <span class="cell-desc">咨询商品、查看历史会话</span>
        </div>
        <span class="arrow">→</span>
      </router-link>

      <router-link to="/seckill" class="cell">
        <div>
          <span class="cell-title">限时秒杀</span>
          <span class="cell-desc">查看正在进行的秒杀活动</span>
        </div>
        <span class="arrow">→</span>
      </router-link>
    </section>

    <section v-if="auth.isLogin()" class="actions">
      <button class="logout" type="button" @click="logout">退出登录</button>
    </section>

    <footer class="footer">
      <span>YOUYU GROUP MALL</span>
      <span>脚手架能力演示</span>
    </footer>
  </div>
</template>

<style scoped>
.profile {
  min-height: 100vh;
  padding-bottom: 30px;
}

.user-card {
  display: flex;
  align-items: center;
  gap: 14px;
  margin: 6px 18px 0;
  padding: 18px;
  border-radius: 20px;
  background: linear-gradient(140deg, #fff6ec, #f6e5d4);
  border: 1px solid rgba(228, 87, 46, 0.18);
}

.avatar {
  width: 54px;
  height: 54px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--ink);
  color: #fff5e7;
  font-family: var(--display);
  font-size: 22px;
  font-weight: 900;
}

.user-main h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 800;
}

.user-main p {
  margin: 5px 0 0;
  font-size: 10.5px;
  color: var(--muted);
}

.guest-card {
  margin: 6px 18px 0;
  padding: 26px 20px;
  border-radius: 20px;
  border: 1px dashed var(--line);
  background: var(--card);
  text-align: center;
}

.guest-card h2 {
  margin: 0;
  font-family: var(--display);
  font-size: 20px;
  font-weight: 900;
}

.guest-card p {
  margin: 10px 0 18px;
  font-size: 11px;
  line-height: 1.7;
  color: var(--muted);
}

.primary {
  width: 100%;
  height: 44px;
  border-radius: 999px;
  background: var(--ink);
  color: #fff5e7;
  font-size: 12.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
}

.cells {
  margin: 18px 18px 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.cell {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 15px 16px;
  border-radius: 16px;
  border: 1px solid var(--line);
  background: var(--card);
}

.cell-title {
  display: block;
  font-size: 12px;
  font-weight: 700;
}

.cell-desc {
  display: block;
  margin-top: 5px;
  font-size: 10px;
  color: var(--muted);
  line-height: 1.5;
}

.arrow {
  flex: none;
  font-size: 12px;
  color: var(--muted);
}

.actions {
  padding: 20px 18px 0;
}

.logout {
  width: 100%;
  height: 42px;
  border-radius: 999px;
  border: 1px solid var(--line);
  background: var(--card);
  font-size: 12px;
  font-weight: 700;
  color: var(--tomato-deep);
}

.footer {
  margin-top: 30px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  font-size: 8.5px;
  letter-spacing: 0.18em;
  color: var(--muted);
}
</style>
