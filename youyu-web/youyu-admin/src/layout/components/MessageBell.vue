<template>
  <div class="message-bell">
    <el-popover
      placement="bottom-end"
      :width="360"
      trigger="click"
      @show="onOpen"
    >
      <template #reference>
        <div class="bell-trigger">
          <el-badge :value="unreadCount.total" :hidden="unreadCount.total === 0" :max="99">
            <el-icon :size="20"><Bell /></el-icon>
          </el-badge>
        </div>
      </template>

      <div class="bell-panel">
        <div class="bell-header">
          <span>消息</span>
          <el-button link type="primary" size="small" :disabled="unreadCount.total === 0" @click="handleReadAll">
            全部已读
          </el-button>
        </div>

        <el-tabs v-model="activeTab" @tab-change="handleTabChange">
          <el-tab-pane label="全部" name="all" />
          <el-tab-pane label="公告" name="notice" />
          <el-tab-pane label="站内信" name="message" />
        </el-tabs>

        <div v-loading="loading" class="bell-list">
          <div v-if="messages.length === 0" class="bell-empty">暂无消息</div>
          <div
            v-for="item in messages"
            :key="item.id"
            class="bell-item"
            :class="{ unread: isUnread(item) }"
            @click="openDetail(item)"
          >
            <div class="bell-item-title">
              <el-tag v-if="item.messageKind === 1" type="warning" size="small">公告</el-tag>
              <el-tag v-else type="primary" size="small">站内信</el-tag>
              <span class="title">{{ item.title }}</span>
            </div>
            <div class="bell-item-time">{{ formatDateTime(item.publishTime) }}</div>
          </div>
          <div v-if="hasMore" class="bell-more">
            <el-button link type="primary" size="small" :loading="loadingMore" @click="loadMore">
              加载更多
            </el-button>
          </div>
        </div>

        <div class="bell-footer">
          <el-button link type="primary" size="small" @click="goMessageCenter">
            查看全部 →
          </el-button>
        </div>
      </div>
    </el-popover>

    <el-dialog v-model="detailVisible" :title="detail?.title || '消息详情'" width="560px">
      <div v-if="detail" class="detail-body">
        <div class="detail-meta">
          <el-tag v-if="detail.messageKind === 1" type="warning" size="small">公告</el-tag>
          <el-tag v-else type="primary" size="small">站内信</el-tag>
          <span class="meta-time">{{ formatDateTime(detail.publishTime) }}</span>
        </div>
        <div class="detail-content">{{ detail.content }}</div>
        <div v-if="detail.actionType === 2 && detail.linkUrl" class="detail-link">
          <el-button type="primary" link @click="openLink(detail.linkUrl)">查看详情 →</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Bell } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import {
  getUnreadCount,
  getMyMessages,
  getMessageDetail,
  readAllMessages
} from '@/api/message'
import type { Message, MessageDetail, UnreadCount } from '@/types'

const unreadCount = ref<UnreadCount>({ total: 0, notice: 0, message: 0 })
const messages = ref<Message[]>([])
const activeTab = ref<'all' | 'notice' | 'message'>('all')
const loading = ref(false)
const loadingMore = ref(false)
const detailVisible = ref(false)
const detail = ref<MessageDetail | null>(null)

const router = useRouter()
const page = ref(1)
const hasMore = ref(false)

/** 防止快速切 tab 时旧请求覆盖新结果 */
let loadSeq = 0

const tabToKind = (tab: typeof activeTab.value): number | null =>
  tab === 'notice' ? 1 : tab === 'message' ? 2 : null

const loadUnread = async () => {
  try {
    const res = await getUnreadCount()
    unreadCount.value = res.data
  } catch (error) {
    console.error('加载未读消息数失败:', error)
  }
}

const loadMessages = async (reset = true) => {
  const seq = ++loadSeq
  if (reset) page.value = 1
  if (reset) {
    loading.value = true
    loadingMore.value = false
  } else {
    loadingMore.value = true
    loading.value = false
  }
  try {
    const res = await getMyMessages({
      page: page.value,
      pageSize: 10,
      messageKind: tabToKind(activeTab.value)
    })
    if (seq !== loadSeq) return
    const records = res.data.list ?? []
    messages.value = reset ? records : [...messages.value, ...records]
    hasMore.value = messages.value.length < Number(res.data.total ?? 0)
  } catch (error) {
    console.error('加载消息列表失败:', error)
    if (!reset) page.value = Math.max(1, page.value - 1)
  } finally {
    if (seq === loadSeq) {
      loading.value = false
      loadingMore.value = false
    }
  }
}

const handleTabChange = () => {
  loadMessages(true)
}

const loadMore = () => {
  page.value += 1
  loadMessages(false)
}

const onOpen = () => {
  loadMessages(true)
}

const isUnread = (item: Message) => item.read !== true

const openDetail = async (item: Message) => {
  try {
    const res = await getMessageDetail(item.id)
    detail.value = res.data
    detailVisible.value = true
    // 详情接口已自动置读，同步当前项与未读数
    item.read = true
    loadUnread()
  } catch (error) {
    console.error('加载消息详情失败:', error)
  }
}

const handleReadAll = async () => {
  try {
    await readAllMessages(tabToKind(activeTab.value) ?? undefined)
    ElMessage.success('已全部标记为已读')
    messages.value.forEach((m) => {
      m.read = true
    })
    loadUnread()
  } catch (error) {
    console.error('全部已读失败:', error)
  }
}

/** 跳到消息中心（静态路由，不依赖菜单与权限码） */
const goMessageCenter = () => {
  router.push('/messages')
}

const openLink = (url: string) => {
  if (!/^https?:\/\//i.test(url)) {
    ElMessage.warning('链接不合法，已阻止打开')
    return
  }
  window.open(url, '_blank', 'noopener,noreferrer')
}

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 16) : '-')

let timer: number | undefined

/** 消息中心里读掉消息后立即同步未读数，不用等 60 秒轮询 */
const onMessageRead = () => {
  loadUnread()
}

onMounted(() => {
  loadUnread()
  timer = window.setInterval(loadUnread, 60_000)
  window.addEventListener('yy:message-read', onMessageRead)
})

onUnmounted(() => {
  if (timer) window.clearInterval(timer)
  window.removeEventListener('yy:message-read', onMessageRead)
})
</script>

<style scoped lang="scss">
.bell-trigger {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 4px;
  cursor: pointer;
  transition: background-color 0.3s;

  &:hover {
    background-color: #f5f7fa;
  }
}

.bell-panel {
  .bell-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    font-weight: 600;
  }

  .bell-list {
    max-height: 320px;
    overflow-y: auto;

    .bell-empty {
      text-align: center;
      color: var(--el-text-color-secondary);
      padding: 24px 0;
    }

    .bell-more {
      text-align: center;
      padding: 8px 0 4px;
    }

    .bell-footer {
      border-top: 1px solid var(--el-border-color-lighter);
      padding: 6px 0 2px;
      text-align: center;
    }

    .bell-item {
      padding: 10px 4px;
      border-bottom: 1px solid var(--el-border-color-lighter);
      cursor: pointer;

      &:last-child {
        border-bottom: none;
      }

      &:hover {
        background-color: var(--el-fill-color-light);
      }

      .bell-item-title {
        display: flex;
        align-items: center;
        gap: 6px;

        .title {
          font-weight: 500;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
      }

      .bell-item-time {
        margin-top: 4px;
        font-size: 12px;
        color: var(--el-text-color-secondary);
      }

      &.unread .title {
        font-weight: 700;
        color: var(--el-text-color-primary);
      }
    }
  }
}

.detail-body {
  .detail-meta {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 12px;

    .meta-time {
      color: var(--el-text-color-secondary);
      font-size: 13px;
    }
  }

  .detail-content {
    white-space: pre-wrap;
    word-break: break-word;
    line-height: 1.7;
  }

  .detail-link {
    margin-top: 16px;
  }
}
</style>
