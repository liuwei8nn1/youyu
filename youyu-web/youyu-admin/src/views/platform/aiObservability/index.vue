<template>
  <div class="ai-observability">
    <el-card>
      <template #header>
        <div class="card-header">
          <div>
            <span class="title">AI 运行观测</span>
            <span class="subtitle">调用账本、用量统计与会话追踪（只读）</span>
          </div>
          <el-button :icon="Refresh" :loading="activeLoading" @click="refreshActive">刷新</el-button>
        </div>
      </template>

      <el-tabs v-model="activeTab">
        <!-- ==================== 调用账本 ==================== -->
        <el-tab-pane label="调用账本" name="call">
          <el-form :inline="true" :model="callQuery" class="search-form">
            <el-form-item label="用户 ID">
              <el-input-number v-model="callQuery.userId" :min="1" controls-position="right" style="width: 130px" />
            </el-form-item>
            <el-form-item label="会话 ID">
              <el-input-number
                v-model="callQuery.conversationId"
                :min="1"
                controls-position="right"
                style="width: 140px"
              />
            </el-form-item>
            <el-form-item label="场景">
              <el-input v-model="callQuery.sceneCode" placeholder="如 PRODUCT_QA" clearable style="width: 150px" />
            </el-form-item>
            <el-form-item label="调用类型">
              <el-select v-model="callQuery.callType" placeholder="全部" clearable style="width: 130px">
                <el-option v-for="item in callTypeOptions" :key="item" :label="item" :value="item" />
              </el-select>
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="callQuery.status" placeholder="全部" clearable style="width: 110px">
                <el-option label="成功" :value="1" />
                <el-option label="失败" :value="0" />
                <el-option label="运行中" :value="2" />
                <el-option label="部分" :value="3" />
              </el-select>
            </el-form-item>
            <el-form-item label="模型">
              <el-input v-model="callQuery.model" placeholder="模型编码" clearable style="width: 160px" />
            </el-form-item>
            <el-form-item label="TraceId">
              <el-input v-model="callQuery.traceId" placeholder="精确匹配" clearable style="width: 170px" />
            </el-form-item>
            <el-form-item label="时间">
              <el-date-picker
                v-model="callTimeRange"
                type="datetimerange"
                range-separator="至"
                start-placeholder="开始"
                end-placeholder="结束"
                value-format="YYYY-MM-DDTHH:mm:ss"
                style="width: 350px"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="handleCallQuery">查询</el-button>
              <el-button @click="resetCallQuery">重置</el-button>
            </el-form-item>
          </el-form>

          <el-table v-loading="callLoading" :data="callRecords" border stripe>
            <el-table-column label="时间" width="165">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="84">
              <template #default="{ row }">
                <el-tag :type="callStatusTag(row.status)" size="small">{{ callStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="sceneCode" label="场景" min-width="120" show-overflow-tooltip />
            <el-table-column prop="callType" label="类型" width="96" />
            <el-table-column label="模型 / 提供商" min-width="200" show-overflow-tooltip>
              <template #default="{ row }">
                <div>{{ row.model }}</div>
                <div class="muted">{{ row.providerCode }}</div>
              </template>
            </el-table-column>
            <el-table-column label="Token（入/出）" width="130" align="right">
              <template #default="{ row }">
                {{ row.promptTokens }} / {{ row.completionTokens }}
              </template>
            </el-table-column>
            <el-table-column label="费用" width="105" align="right">
              <template #default="{ row }">{{ formatCost(row.costMicros) }}</template>
            </el-table-column>
            <el-table-column label="耗时" width="92" align="right">
              <template #default="{ row }">{{ formatDuration(row.processingTimeMs) }}</template>
            </el-table-column>
            <el-table-column prop="userId" label="用户" width="84" />
            <el-table-column label="会话 / 轮次" width="125">
              <template #default="{ row }">
                {{ row.conversationId || '-' }} / {{ row.turnId || '-' }}
              </template>
            </el-table-column>
            <el-table-column prop="traceId" label="TraceId" width="170" show-overflow-tooltip />
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link @click="openCallDetail(row.id)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-model:current-page="callQuery.page"
            v-model:page-size="callQuery.pageSize"
            :total="callTotal"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            class="pagination"
            @size-change="handleCallSizeChange"
            @current-change="loadCallRecords"
          />
        </el-tab-pane>

        <!-- ==================== 用量统计 ==================== -->
        <el-tab-pane label="用量统计" name="usage">
          <el-form :inline="true" :model="usageQuery" class="search-form">
            <el-form-item label="用户 ID">
              <el-input-number v-model="usageQuery.userId" :min="1" controls-position="right" style="width: 130px" />
            </el-form-item>
            <el-form-item label="场景">
              <el-input v-model="usageQuery.sceneCode" placeholder="如 PRODUCT_QA" clearable style="width: 160px" />
            </el-form-item>
            <el-form-item label="统计日期">
              <el-date-picker
                v-model="usageDateRange"
                type="daterange"
                range-separator="至"
                start-placeholder="开始日期"
                end-placeholder="结束日期"
                value-format="YYYY-MM-DD"
                style="width: 260px"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="handleUsageQuery">查询</el-button>
              <el-button @click="resetUsageQuery">重置</el-button>
            </el-form-item>
          </el-form>

          <div class="summary-row">
            <div class="summary-item">
              <span class="summary-label">当前页调用次数</span>
              <b>{{ usagePageSummary.calls }}</b>
            </div>
            <div class="summary-item">
              <span class="summary-label">当前页成功 / 失败</span>
              <b>{{ usagePageSummary.success }} / {{ usagePageSummary.fail }}</b>
            </div>
            <div class="summary-item">
              <span class="summary-label">当前页 Token</span>
              <b>{{ usagePageSummary.tokens }}</b>
            </div>
            <div class="summary-item">
              <span class="summary-label">当前页费用</span>
              <b>{{ formatCost(usagePageSummary.costMicros) }}</b>
            </div>
          </div>

          <el-table v-loading="usageLoading" :data="usageStats" border stripe>
            <el-table-column prop="statDate" label="日期" width="120" />
            <el-table-column prop="userId" label="用户 ID" width="100" />
            <el-table-column prop="sceneCode" label="场景" min-width="140" />
            <el-table-column prop="callCount" label="调用次数" width="100" align="right" />
            <el-table-column prop="successCount" label="成功" width="90" align="right" />
            <el-table-column prop="failCount" label="失败" width="90" align="right" />
            <el-table-column prop="promptTokens" label="输入 Token" width="120" align="right" />
            <el-table-column prop="completionTokens" label="输出 Token" width="120" align="right" />
            <el-table-column prop="totalTokens" label="总 Token" width="110" align="right" />
            <el-table-column label="费用" width="115" align="right">
              <template #default="{ row }">{{ formatCost(row.costMicros) }}</template>
            </el-table-column>
            <el-table-column label="平均耗时" width="110" align="right">
              <template #default="{ row }">
                {{ formatDuration(row.callCount ? Math.round(row.totalProcessingTimeMs / row.callCount) : 0) }}
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-model:current-page="usageQuery.page"
            v-model:page-size="usageQuery.pageSize"
            :total="usageTotal"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            class="pagination"
            @size-change="handleUsageSizeChange"
            @current-change="loadUsageStats"
          />
        </el-tab-pane>

        <!-- ==================== 会话追踪 ==================== -->
        <el-tab-pane label="会话追踪" name="conversation">
          <el-form :inline="true" :model="conversationQuery" class="search-form">
            <el-form-item label="用户 ID">
              <el-input-number
                v-model="conversationQuery.userId"
                :min="1"
                controls-position="right"
                style="width: 130px"
              />
            </el-form-item>
            <el-form-item label="标题">
              <el-input v-model="conversationQuery.keyword" placeholder="模糊匹配" clearable style="width: 180px" />
            </el-form-item>
            <el-form-item label="状态">
              <el-select v-model="conversationQuery.status" placeholder="全部" clearable style="width: 120px">
                <el-option label="正常" :value="1" />
                <el-option label="已删除" :value="0" />
              </el-select>
            </el-form-item>
            <el-form-item label="创建时间">
              <el-date-picker
                v-model="conversationTimeRange"
                type="datetimerange"
                range-separator="至"
                start-placeholder="开始"
                end-placeholder="结束"
                value-format="YYYY-MM-DDTHH:mm:ss"
                style="width: 350px"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="handleConversationQuery">查询</el-button>
              <el-button @click="resetConversationQuery">重置</el-button>
            </el-form-item>
          </el-form>

          <el-table v-loading="conversationLoading" :data="conversations" border stripe>
            <el-table-column prop="id" label="会话 ID" width="100" />
            <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
            <el-table-column prop="userId" label="用户 ID" width="100" />
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '正常' : '已删除' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="turnCount" label="轮次" width="80" align="right" />
            <el-table-column label="最后消息时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.lastMessageAt) }}</template>
            </el-table-column>
            <el-table-column label="创建时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="120" fixed="right">
              <template #default="{ row }">
                <el-button type="primary" link @click="openConversationTrace(row.id)">查看追踪</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-model:current-page="conversationQuery.page"
            v-model:page-size="conversationQuery.pageSize"
            :total="conversationTotal"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            class="pagination"
            @size-change="handleConversationSizeChange"
            @current-change="loadConversations"
          />
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 调用账本详情 -->
    <el-drawer v-model="callDetailVisible" title="调用账本详情" size="60%">
      <div v-loading="callDetailLoading">
        <template v-if="callDetail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="记录 ID">{{ callDetail.id }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="callStatusTag(callDetail.status)" size="small">
                {{ callStatusText(callDetail.status) }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="时间">{{ formatDateTime(callDetail.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="用户 ID">{{ callDetail.userId }}</el-descriptions-item>
            <el-descriptions-item label="场景">{{ callDetail.sceneCode }}</el-descriptions-item>
            <el-descriptions-item label="调用类型">{{ callDetail.callType }}</el-descriptions-item>
            <el-descriptions-item label="模型">{{ callDetail.model }}</el-descriptions-item>
            <el-descriptions-item label="提供商">{{ callDetail.providerCode }}</el-descriptions-item>
            <el-descriptions-item label="会话 / 轮次">
              {{ callDetail.conversationId || '-' }} / {{ callDetail.turnId || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="TraceId">{{ callDetail.traceId || '-' }}</el-descriptions-item>
            <el-descriptions-item label="输入 / 输出 Token">
              {{ callDetail.promptTokens }} / {{ callDetail.completionTokens }}（共 {{ callDetail.totalTokens }}）
            </el-descriptions-item>
            <el-descriptions-item label="费用 / 耗时">
              {{ formatCost(callDetail.costMicros) }} / {{ formatDuration(callDetail.processingTimeMs) }}
            </el-descriptions-item>
            <el-descriptions-item label="错误码" :span="2">{{ callDetail.errorCode || '-' }}</el-descriptions-item>
          </el-descriptions>

          <div class="detail-section">
            <div class="section-title">请求正文</div>
            <pre class="content-block">{{ callDetail.requestContent || '未记录（内容采集开关关闭或该调用未保存正文）' }}</pre>
          </div>
          <div class="detail-section">
            <div class="section-title">响应正文</div>
            <pre class="content-block">{{ callDetail.responseContent || '未记录（内容采集开关关闭、流式中断或该调用无响应正文）' }}</pre>
          </div>
        </template>
      </div>
    </el-drawer>

    <!-- 会话追踪详情 -->
    <el-drawer v-model="traceVisible" :title="traceTitle" size="78%" destroy-on-close>
      <div v-loading="traceLoading">
        <template v-if="traceDetail">
          <el-descriptions :column="3" border size="small">
            <el-descriptions-item label="会话 ID">{{ traceDetail.id }}</el-descriptions-item>
            <el-descriptions-item label="用户 ID">{{ traceDetail.userId }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="traceDetail.status === 1 ? 'success' : 'info'" size="small">
                {{ traceDetail.status === 1 ? '正常' : '已删除' }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="标题" :span="3">{{ traceDetail.title || '-' }}</el-descriptions-item>
            <el-descriptions-item label="轮次数">{{ traceDetail.turnCount }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatDateTime(traceDetail.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="最后消息">{{ formatDateTime(traceDetail.lastMessageAt) }}</el-descriptions-item>
          </el-descriptions>

          <el-empty v-if="!traceDetail.turns.length" description="该会话暂无轮次记录" />

          <div v-for="(turn, index) in traceDetail.turns" :key="turn.id" class="turn-card">
            <div class="turn-header">
              <div class="turn-title">
                <span>第 {{ index + 1 }} 轮</span>
                <span class="muted">turnId #{{ turn.id }}</span>
                <el-tag :type="callStatusTag(turn.status)" size="small">{{ callStatusText(turn.status) }}</el-tag>
                <span class="muted">{{ formatDateTime(turn.createTime) }}</span>
              </div>
              <div class="muted">traceId: {{ turn.traceId || '-' }}</div>
            </div>

            <div class="section-title">用户问题</div>
            <pre class="content-block">{{ turn.userMessage?.content || '-' }}</pre>

            <el-collapse v-model="turnExpanded">
              <el-collapse-item :name="`plan-${turn.id}`">
                <template #title>
                  <span class="collapse-title">检索规划与检索快照</span>
                  <el-tag size="small" type="info" style="margin-left: 8px">
                    {{ turn.needRetrieval ? '需检索' : '不检索' }}
                  </el-tag>
                  <el-tag v-if="turn.intent" size="small" style="margin-left: 6px">{{ turn.intent }}</el-tag>
                  <el-tag v-if="turn.degradedCode" size="small" type="warning" style="margin-left: 6px">
                    降级 {{ turn.degradedCode }}
                  </el-tag>
                </template>
                <el-descriptions :column="3" border size="small" class="inner-desc">
                  <el-descriptions-item label="改写查询" :span="3">
                    {{ turn.rewrittenQuery || '-' }}
                  </el-descriptions-item>
                  <el-descriptions-item label="检索方式">{{ turn.retrievalMode || '-' }}</el-descriptions-item>
                  <el-descriptions-item label="词项策略">{{ turn.lexicalStrategy || '-' }}</el-descriptions-item>
                  <el-descriptions-item label="Embedding 模型">{{ turn.embeddingModel || '-' }}</el-descriptions-item>
                  <el-descriptions-item label="词项通道">
                    <el-tag :type="turn.lexicalAvailable ? 'success' : 'info'" size="small">
                      {{ turn.lexicalAvailable ? '可用' : '不可用' }}
                    </el-tag>
                  </el-descriptions-item>
                  <el-descriptions-item label="向量通道">
                    <el-tag :type="turn.vectorAvailable ? 'success' : 'info'" size="small">
                      {{ turn.vectorAvailable ? '可用' : '不可用' }}
                    </el-tag>
                  </el-descriptions-item>
                  <el-descriptions-item label="检索耗时">
                    {{ formatDuration(turn.retrievalElapsedMs) }}
                  </el-descriptions-item>
                </el-descriptions>

                <div class="sub-title">规划关键词</div>
                <pre class="content-block small">{{ prettyJson(turn.keywords) }}</pre>
                <div class="sub-title">Query 词元</div>
                <pre class="content-block small">{{ prettyJson(turn.queryTokens) }}</pre>
                <div class="sub-title">注入模型的片段快照（selectedChunks）</div>
                <pre class="content-block small">{{ prettyJson(turn.selectedChunks) }}</pre>
                <el-collapse v-if="turn.candidateChunks" class="inner-collapse">
                  <el-collapse-item title="候选与融合明细（candidateChunks）">
                    <pre class="content-block small">{{ prettyJson(turn.candidateChunks) }}</pre>
                  </el-collapse-item>
                </el-collapse>
              </el-collapse-item>

              <el-collapse-item :name="`tools-${turn.id}`">
                <template #title>
                  <span class="collapse-title">工具调用</span>
                  <el-tag size="small" type="info" style="margin-left: 8px">{{ turn.toolCalls.length }} 次</el-tag>
                </template>
                <el-empty v-if="!turn.toolCalls.length" description="本轮无工具调用" :image-size="60" />
                <div v-for="call in turn.toolCalls" :key="call.id" class="tool-card">
                  <div class="tool-header">
                    <div>
                      <span class="tool-name">#{{ call.callIndex }} {{ call.toolName }}</span>
                      <el-tag :type="toolStatusTag(call.status)" size="small" style="margin-left: 8px">
                        {{ toolStatusText(call.status) }}
                      </el-tag>
                      <span class="muted" style="margin-left: 8px">{{ formatDuration(call.elapsedMs) }}</span>
                      <span v-if="call.errorCode" class="error-text" style="margin-left: 8px">
                        {{ call.errorCode }}
                      </span>
                    </div>
                    <span class="muted">{{ formatDateTime(call.createTime) }}</span>
                  </div>
                  <div class="sub-title">入参 arguments</div>
                  <pre class="content-block small">{{ prettyJson(call.arguments) }}</pre>
                  <div class="sub-title">结果 result</div>
                  <pre class="content-block small">{{ prettyJson(call.result) }}</pre>
                  <div v-if="call.truncated" class="hint">该结果较长，落库时已按长度截断。</div>
                </div>
              </el-collapse-item>

              <el-collapse-item :name="`calls-${turn.id}`">
                <template #title>
                  <span class="collapse-title">模型调用账本</span>
                  <el-tag size="small" type="info" style="margin-left: 8px">{{ turn.callRecords.length }} 次</el-tag>
                </template>
                <el-empty v-if="!turn.callRecords.length" description="本轮无模型调用记录" :image-size="60" />
                <el-table v-else :data="turn.callRecords" border size="small">
                  <el-table-column label="时间" width="155">
                    <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
                  </el-table-column>
                  <el-table-column label="状态" width="76">
                    <template #default="{ row }">
                      <el-tag :type="callStatusTag(row.status)" size="small">
                        {{ callStatusText(row.status) }}
                      </el-tag>
                    </template>
                  </el-table-column>
                  <el-table-column prop="callType" label="类型" width="90" />
                  <el-table-column prop="model" label="模型" min-width="160" show-overflow-tooltip />
                  <el-table-column label="Token 入/出" width="120" align="right">
                    <template #default="{ row }">{{ row.promptTokens }} / {{ row.completionTokens }}</template>
                  </el-table-column>
                  <el-table-column label="费用" width="95" align="right">
                    <template #default="{ row }">{{ formatCost(row.costMicros) }}</template>
                  </el-table-column>
                  <el-table-column label="耗时" width="86" align="right">
                    <template #default="{ row }">{{ formatDuration(row.processingTimeMs) }}</template>
                  </el-table-column>
                  <el-table-column label="操作" width="76">
                    <template #default="{ row }">
                      <el-button type="primary" link @click="openCallDetail(row.id)">详情</el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </el-collapse-item>
            </el-collapse>

            <div class="section-title">助手回答</div>
            <template v-if="turn.assistantMessage?.reasoningContent">
              <div class="sub-title">思考内容</div>
              <pre class="content-block reasoning">{{ turn.assistantMessage.reasoningContent }}</pre>
            </template>
            <pre class="content-block">{{ turn.assistantMessage?.content || '-' }}</pre>
            <div v-if="turn.errorCode" class="error-text">错误码：{{ turn.errorCode }}</div>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import {
  getAiCallRecordDetail,
  getAiCallRecordPage,
  getAiConversationDetail,
  getAiConversationPage,
  getAiUsageStatsPage,
  type AiCallRecord,
  type AiConversationDetail,
  type AiConversationTrace,
  type AiUsageStat
} from '@/api/ai'

const callTypeOptions = ['chat', 'summary', 'plan', 'embedding', 'polish', 'generate']

const activeTab = ref<'call' | 'usage' | 'conversation'>('call')
const callTimeRange = ref<[string, string] | null>(null)
const usageDateRange = ref<[string, string] | null>(null)
const conversationTimeRange = ref<[string, string] | null>(null)

// ==================== 调用账本 ====================
const callLoading = ref(false)
const callRecords = ref<AiCallRecord[]>([])
const callTotal = ref(0)
const callQuery = reactive({
  page: 1,
  pageSize: 10,
  userId: undefined as number | undefined,
  conversationId: undefined as number | undefined,
  sceneCode: '',
  callType: '',
  model: '',
  status: undefined as number | undefined,
  traceId: ''
})

const loadCallRecords = async () => {
  callLoading.value = true
  try {
    const [startTime, endTime] = callTimeRange.value || []
    const res = await getAiCallRecordPage({
      ...callQuery,
      model: callQuery.model.trim() || undefined,
      sceneCode: callQuery.sceneCode.trim() || undefined,
      callType: callQuery.callType || undefined,
      traceId: callQuery.traceId.trim() || undefined,
      startTime: startTime || undefined,
      endTime: endTime || undefined
    })
    callRecords.value = res.data.list
    callTotal.value = res.data.total
  } finally {
    callLoading.value = false
  }
}

const handleCallQuery = () => {
  callQuery.page = 1
  loadCallRecords()
}

const handleCallSizeChange = () => {
  callQuery.page = 1
  loadCallRecords()
}

const resetCallQuery = () => {
  callQuery.page = 1
  callQuery.pageSize = 10
  callQuery.userId = undefined
  callQuery.conversationId = undefined
  callQuery.sceneCode = ''
  callQuery.callType = ''
  callQuery.model = ''
  callQuery.status = undefined
  callQuery.traceId = ''
  callTimeRange.value = null
  loadCallRecords()
}

// ==================== 用量统计 ====================
const usageLoading = ref(false)
const usageStats = ref<AiUsageStat[]>([])
const usageTotal = ref(0)
const usageQuery = reactive({
  page: 1,
  pageSize: 10,
  userId: undefined as number | undefined,
  sceneCode: ''
})

const usagePageSummary = computed(() => {
  return usageStats.value.reduce(
    (acc, row) => {
      acc.calls += row.callCount || 0
      acc.success += row.successCount || 0
      acc.fail += row.failCount || 0
      acc.tokens += row.totalTokens || 0
      acc.costMicros += row.costMicros || 0
      return acc
    },
    { calls: 0, success: 0, fail: 0, tokens: 0, costMicros: 0 }
  )
})

const loadUsageStats = async () => {
  usageLoading.value = true
  try {
    const [startDate, endDate] = usageDateRange.value || []
    const res = await getAiUsageStatsPage({
      ...usageQuery,
      sceneCode: usageQuery.sceneCode.trim() || undefined,
      startDate: startDate || undefined,
      endDate: endDate || undefined
    })
    usageStats.value = res.data.list
    usageTotal.value = res.data.total
  } finally {
    usageLoading.value = false
  }
}

const handleUsageQuery = () => {
  usageQuery.page = 1
  loadUsageStats()
}

const handleUsageSizeChange = () => {
  usageQuery.page = 1
  loadUsageStats()
}

const resetUsageQuery = () => {
  usageQuery.page = 1
  usageQuery.pageSize = 10
  usageQuery.userId = undefined
  usageQuery.sceneCode = ''
  usageDateRange.value = null
  loadUsageStats()
}

// ==================== 会话追踪 ====================
const conversationLoading = ref(false)
const conversations = ref<AiConversationTrace[]>([])
const conversationTotal = ref(0)
const conversationQuery = reactive({
  page: 1,
  pageSize: 10,
  userId: undefined as number | undefined,
  keyword: '',
  status: undefined as number | undefined
})

const loadConversations = async () => {
  conversationLoading.value = true
  try {
    const [startTime, endTime] = conversationTimeRange.value || []
    const res = await getAiConversationPage({
      ...conversationQuery,
      keyword: conversationQuery.keyword.trim() || undefined,
      startTime: startTime || undefined,
      endTime: endTime || undefined
    })
    conversations.value = res.data.list
    conversationTotal.value = res.data.total
  } finally {
    conversationLoading.value = false
  }
}

const handleConversationQuery = () => {
  conversationQuery.page = 1
  loadConversations()
}

const handleConversationSizeChange = () => {
  conversationQuery.page = 1
  loadConversations()
}

const resetConversationQuery = () => {
  conversationQuery.page = 1
  conversationQuery.pageSize = 10
  conversationQuery.userId = undefined
  conversationQuery.keyword = ''
  conversationQuery.status = undefined
  conversationTimeRange.value = null
  loadConversations()
}

// ==================== 调用账本详情 ====================
const callDetailVisible = ref(false)
const callDetailLoading = ref(false)
const callDetail = ref<AiCallRecord | null>(null)

const openCallDetail = async (id: number) => {
  callDetailVisible.value = true
  callDetail.value = null
  callDetailLoading.value = true
  try {
    const res = await getAiCallRecordDetail(id)
    callDetail.value = res.data
  } finally {
    callDetailLoading.value = false
  }
}

// ==================== 会话追踪详情 ====================
const traceVisible = ref(false)
const traceLoading = ref(false)
const traceDetail = ref<AiConversationDetail | null>(null)
const traceTitle = computed(() => (traceDetail.value ? `会话追踪 #${traceDetail.value.id}` : '会话追踪'))
const turnExpanded = ref<string[]>([])

const openConversationTrace = async (id: number) => {
  traceVisible.value = true
  traceDetail.value = null
  turnExpanded.value = []
  traceLoading.value = true
  try {
    const res = await getAiConversationDetail(id)
    traceDetail.value = res.data
    turnExpanded.value = res.data.turns.map((turn) => `plan-${turn.id}`)
  } finally {
    traceLoading.value = false
  }
}

// ==================== 通用格式化 ====================
const formatDateTime = (value?: string | null) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const formatCost = (micros?: number | null) => `¥${((micros || 0) / 1_000_000).toFixed(6)}`

const formatDuration = (ms?: number | null) => {
  if (ms == null) return '-'
  if (ms >= 1000) return `${(ms / 1000).toFixed(2)} s`
  return `${ms} ms`
}

const prettyJson = (value?: string | null) => {
  if (!value) return '-'
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

const callStatusText = (status?: number) => {
  if (status === 1) return '成功'
  if (status === 0) return '失败'
  if (status === 2) return '运行中'
  if (status === 3) return '部分'
  return '-'
}

const callStatusTag = (status?: number): 'success' | 'danger' | 'warning' | 'info' => {
  if (status === 1) return 'success'
  if (status === 0) return 'danger'
  if (status === 2) return 'warning'
  return 'info'
}

const toolStatusText = (status?: number) => {
  if (status === 1) return '成功'
  if (status === 0) return '失败'
  if (status === 2) return '超时'
  return '-'
}

const toolStatusTag = (status?: number): 'success' | 'danger' | 'warning' | 'info' => {
  if (status === 1) return 'success'
  if (status === 0) return 'danger'
  if (status === 2) return 'warning'
  return 'info'
}

// ==================== 生命周期与 Tab 切换 ====================
const loadedTabs = reactive({ call: false, usage: false, conversation: false })

const activeLoading = computed(() => {
  if (activeTab.value === 'usage') return usageLoading.value
  if (activeTab.value === 'conversation') return conversationLoading.value
  return callLoading.value
})

const loadActiveTab = () => {
  if (activeTab.value === 'usage' && !loadedTabs.usage) {
    loadedTabs.usage = true
    loadUsageStats()
  } else if (activeTab.value === 'conversation' && !loadedTabs.conversation) {
    loadedTabs.conversation = true
    loadConversations()
  } else if (activeTab.value === 'call' && !loadedTabs.call) {
    loadedTabs.call = true
    loadCallRecords()
  }
}

const refreshActive = () => {
  if (activeTab.value === 'usage') loadUsageStats()
  else if (activeTab.value === 'conversation') loadConversations()
  else loadCallRecords()
}

watch(activeTab, () => {
  loadActiveTab()
})

onMounted(() => {
  loadActiveTab()
})
</script>

<style scoped>
.ai-observability {
  padding: 4px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.title {
  font-size: 16px;
  font-weight: 600;
}

.subtitle {
  margin-left: 10px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.search-form {
  margin-bottom: 8px;
}

.pagination {
  margin-top: 14px;
  justify-content: flex-end;
}

.muted {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.hint {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

.error-text {
  color: var(--el-color-danger);
  font-size: 12px;
}

.summary-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 14px;
  padding: 12px 16px;
  background: var(--el-fill-color-lighter);
  border-radius: 6px;
}

.summary-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.summary-label {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.summary-item b {
  font-size: 18px;
  color: var(--el-text-color-primary);
}

.content-block {
  margin: 6px 0 12px;
  padding: 10px 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
  line-height: 1.6;
  max-height: 320px;
  overflow: auto;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

.content-block.small {
  max-height: 240px;
}

.content-block.reasoning {
  border-left: 3px solid var(--el-color-warning);
}

.detail-section {
  margin-top: 16px;
}

.section-title {
  margin: 14px 0 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.sub-title {
  margin-top: 10px;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.turn-card {
  margin-top: 16px;
  padding: 14px 16px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-bg-color);
}

.turn-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.turn-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
}

.collapse-title {
  font-weight: 600;
}

.inner-desc {
  margin-bottom: 8px;
}

.inner-collapse {
  margin-top: 8px;
}

.tool-card {
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
}

.tool-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.tool-name {
  font-weight: 600;
  font-size: 13px;
}
</style>