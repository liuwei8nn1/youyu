<template>
  <div class="message-center">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>消息中心</span>
          <div class="header-actions">
            <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
            <el-button type="primary" :disabled="unreadOnPage === 0" @click="handleReadAll">
              本页全部已读
            </el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="search-form">
        <el-form-item label="类型">
          <el-select
            v-model="query.messageKind"
            placeholder="全部"
            clearable
            style="width: 140px"
            @change="handleQuery"
          >
            <el-option
              v-for="item in messageKindOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="分类">
          <el-select
            v-model="query.category"
            placeholder="全部"
            clearable
            style="width: 160px"
            @change="handleQuery"
          >
            <el-option
              v-for="item in messageCategoryOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <div v-loading="loading" class="msg-list">
        <el-empty v-if="!loading && records.length === 0" description="暂无消息" />
        <div
          v-for="item in records"
          :key="item.id"
          class="msg-item"
          :class="{ unread: item.read !== true }"
          @click="openDetail(item)"
        >
          <div class="msg-head">
            <el-tag :type="item.messageKind === 1 ? 'warning' : 'primary'" size="small">
              {{ enumLabel(messageKindOptions, item.messageKind) }}
            </el-tag>
            <el-tag v-if="item.pinned === 1" type="danger" size="small" effect="plain">置顶</el-tag>
            <span class="title">{{ item.title }}</span>
            <span v-if="item.read !== true" class="dot" />
          </div>
          <div class="msg-meta">
            <span>{{ enumLabel(messageCategoryOptions, item.category) }}</span>
            <span v-if="item.senderName">{{ item.senderName }}</span>
            <span>{{ formatDateTime(item.publishTime) }}</span>
          </div>
        </div>
      </div>

      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        class="pagination"
        @size-change="handleSizeChange"
        @current-change="load"
      />
    </el-card>

    <el-dialog v-model="detailVisible" :title="detail?.title || '消息详情'" width="600px">
      <div v-if="detail" class="detail-body">
        <div class="detail-meta">
          <el-tag :type="detail.messageKind === 1 ? 'warning' : 'primary'" size="small">
            {{ enumLabel(messageKindOptions, detail.messageKind) }}
          </el-tag>
          <el-tag type="info" size="small" effect="plain">
            {{ enumLabel(messageCategoryOptions, detail.category) }}
          </el-tag>
          <span v-if="detail.senderName">{{ detail.senderName }}</span>
          <span>{{ formatDateTime(detail.publishTime) }}</span>
        </div>
        <div class="detail-content">{{ detail.content }}</div>
        <div v-if="detail.actionType === 2 && detail.linkUrl" class="detail-link">
          <el-button type="primary" link @click="openLink(detail.linkUrl!)">查看详情 →</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { getMessageDetail, getMyMessages } from '@/api/message'
import { useEnumOptions } from '@/composables/useEnumOptions'
import type { EnumOption, Message, MessageDetail } from '@/types'

const { options: messageKindOptions } = useEnumOptions('messageKind', 'basics')
const { options: messageCategoryOptions } = useEnumOptions('messageCategory', 'basics')

const loading = ref(false)
const records = ref<Message[]>([])
const total = ref(0)
const detailVisible = ref(false)
const detail = ref<MessageDetail | null>(null)

const query = reactive<{
  page: number
  pageSize: number
  messageKind: number | null
  category: number | null
}>({
  page: 1,
  pageSize: 10,
  messageKind: null,
  category: null
})

/** 本页还有几条未读：控制「本页全部已读」按钮可用性 */
const unreadOnPage = computed(() => records.value.filter((m) => m.read !== true).length)

const enumLabel = (options: EnumOption[], value?: number) =>
  options.find((o) => Number(o.value) === value)?.label ?? '-'

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 16) : '-')

async function load() {
  loading.value = true
  try {
    const res = await getMyMessages({
      page: query.page,
      pageSize: query.pageSize,
      messageKind: query.messageKind,
      category: query.category
    })
    records.value = res.data.list ?? []
    total.value = res.data.total ?? 0
  } catch (error) {
    ElMessage.error((error as Error).message || '加载消息失败')
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  query.page = 1
  load()
}

function handleReset() {
  query.messageKind = null
  query.category = null
  query.page = 1
  load()
}

function handleSizeChange() {
  query.page = 1
  load()
}

/**
 * 打开详情。详情接口会自动置读，这里同步本地状态并通知铃铛刷新未读数
 * （铃铛每 60 秒自轮询一次，靠事件让它立即跟上）。
 */
async function openDetail(item: Message) {
  try {
    const res = await getMessageDetail(item.id)
    detail.value = res.data
    detailVisible.value = true
    if (item.read !== true) {
      item.read = true
      window.dispatchEvent(new CustomEvent('yy:message-read'))
    }
  } catch (error) {
    ElMessage.error((error as Error).message || '加载消息详情失败')
  }
}

/** 本页逐条置读：没有批量接口，按当前页未读逐条取详情（详情即置读） */
async function handleReadAll() {
  const unread = records.value.filter((m) => m.read !== true)
  if (unread.length === 0) return
  try {
    await Promise.all(unread.map((m) => getMessageDetail(m.id)))
    unread.forEach((m) => {
      m.read = true
    })
    window.dispatchEvent(new CustomEvent('yy:message-read'))
    ElMessage.success(`已标记 ${unread.length} 条为已读`)
  } catch (error) {
    ElMessage.error((error as Error).message || '标记已读失败')
  }
}

function openLink(url: string) {
  if (!/^https?:\/\//i.test(url)) {
    ElMessage.warning('链接不合法，已阻止打开')
    return
  }
  window.open(url, '_blank', 'noopener,noreferrer')
}

onMounted(load)
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header-actions {
  display: flex;
  gap: 8px;
}

.search-form {
  margin-bottom: 4px;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.msg-list {
  min-height: 200px;
}

.msg-item {
  padding: 14px 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  cursor: pointer;
  transition: background-color 0.15s;
}

.msg-item:hover {
  background-color: var(--el-fill-color-light);
}

.msg-item.unread .title {
  font-weight: 600;
}

.msg-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.msg-head .title {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background-color: var(--el-color-danger);
  flex: none;
}

.msg-meta {
  display: flex;
  gap: 16px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.detail-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 12px;
}

.detail-content {
  white-space: pre-wrap;
  line-height: 1.8;
  color: var(--el-text-color-primary);
}

.detail-link {
  margin-top: 16px;
}
</style>
