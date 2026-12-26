<template>
  <div class="vendor-params-editor">
    <div class="summary-line">
      <el-button type="primary" plain :icon="Setting" @click="openDialog">
        {{ mode === 'model' ? '配置模型级覆盖' : '配置厂商参数' }}
      </el-button>
      <div class="summary-tags">
        <template v-if="summaryItems.length">
          <el-tag v-for="item in summaryItems" :key="item.key" size="small" type="info">{{ item.text }}</el-tag>
        </template>
        <span v-else class="muted">{{ mode === 'model' ? '未覆盖，继承厂商配置' : '未配置，使用厂商默认' }}</span>
      </div>
    </div>
    <div class="hint">
      {{
        mode === 'model'
          ? '只填写需要覆盖的项；留空表示继承所属厂商的配置，保存时不会复制厂商级参数。'
          : '配置该厂商下所有模型的默认参数；模型级配置可覆盖同名项，留空使用厂商内置默认。'
      }}
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="mode === 'model' ? '模型级厂商参数覆盖' : '厂商参数'"
      width="620px"
      append-to-body
      destroy-on-close
    >
      <el-alert
        v-if="mode === 'model' && inheritedItems.length"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        title="未填写的项继承厂商级配置"
      >
        <div class="inherit-tags">
          <el-tag v-for="item in inheritedItems" :key="item.key" size="small">{{ item.text }}</el-tag>
        </div>
      </el-alert>
      <el-alert
        v-else-if="mode === 'model'"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        title="当前所属厂商未配置厂商参数，未填写的项按厂商内置默认处理。"
      />

      <el-form label-width="150px" class="params-form">
        <el-form-item label="思考字段 reasoningKey">
          <el-input
            v-model="form.reasoningKey"
            clearable
            :placeholder="placeholderOf('reasoningKey', '如 reasoningContent，留空使用厂商默认')"
          />
          <div class="hint">模型返回的思考内容所在字段名；仅 CUSTOM / 非预置厂商通常需要显式填写。</div>
        </el-form-item>

        <el-form-item label="思考口径 reasoningMode">
          <el-select v-model="form.reasoningMode" clearable style="width: 100%" :placeholder="modePlaceholder">
            <el-option label="累计全文（CUMULATIVE）" value="CUMULATIVE" />
            <el-option label="增量片段（DELTA）" value="DELTA" />
          </el-select>
          <div class="hint">CUMULATIVE 表示每次返回累计全文，DELTA 表示每次返回新增片段；留空走厂商默认或前缀启发式。</div>
        </el-form-item>

        <el-form-item label="流式回传 usage">
          <el-select v-model="form.streamUsage" style="width: 100%">
            <el-option :label="inheritLabel('流式回传 usage', '开启')" value="" />
            <el-option label="开启" value="true" />
            <el-option label="关闭" value="false" />
          </el-select>
          <div class="hint">
            对应 OpenAI 的 stream_options.include_usage；开启后流式调用才能拿到 token usage。
            <template v-if="mode === 'model'">模型级覆盖当前仅保存、尚未接入请求，实际生效以厂商级配置为准。</template>
          </div>
        </el-form-item>

        <template v-if="showDashscopeOnly">
          <el-form-item label="深度思考 enableThinking">
            <el-select v-model="form.enableThinking" style="width: 100%">
              <el-option :label="inheritLabel('深度思考', '开启')" value="" />
              <el-option label="开启" value="true" />
              <el-option label="关闭" value="false" />
            </el-select>
            <div class="hint">
              对应百炼的 enable_thinking 参数；非百炼厂商通常不适用。
              <template v-if="mode === 'model'">模型级覆盖当前仅保存、尚未接入请求。</template>
            </div>
          </el-form-item>

          <el-form-item label="采样 topK">
            <el-input-number
              v-model="form.topK"
              :min="1"
              :max="1000"
              controls-position="right"
              :placeholder="mode === 'model' && inheritedForm.topK != null ? `继承厂商：${inheritedForm.topK}` : '留空不传'"
            />
            <div class="hint">
              对应百炼的 top_k 参数；留空不传。
              <template v-if="mode === 'model'">模型级覆盖当前仅保存、尚未接入请求。</template>
            </div>
          </el-form-item>
        </template>

        <el-form-item label="扩展参数 extra">
          <div class="extra-list">
            <div v-for="(row, index) in form.extraRows" :key="index" class="extra-row">
              <el-input v-model="row.key" placeholder="参数名，如 foo" style="width: 180px" />
              <el-input v-model="row.value" placeholder='参数值，如 123 / true / "text" / {"a":1}' />
              <el-button type="danger" link :icon="Delete" @click="removeExtraRow(index)" />
            </div>
            <el-button type="primary" link :icon="Plus" @click="addExtraRow">添加扩展参数</el-button>
          </div>
          <div class="hint">
            未建模的厂商参数，会放进 extra 对象原样透传；值按 JSON 解析，解析失败按字符串保存。
            <template v-if="mode === 'model'">模型级 extra 当前仅保存、尚未接入请求。</template>
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="applyChanges">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { Delete, Plus, Setting } from '@element-plus/icons-vue'

interface ExtraRow {
  key: string
  value: string
}

interface ParamsForm {
  reasoningKey: string
  reasoningMode: string
  streamUsage: '' | 'true' | 'false'
  enableThinking: '' | 'true' | 'false'
  topK: number | null
  extraRows: ExtraRow[]
}

interface SummaryItem {
  key: string
  text: string
}

interface ParsedParams {
  reasoningKey?: string
  reasoningMode?: string
  streamUsage?: boolean
  enableThinking?: boolean
  topK?: number
  extra?: Record<string, unknown>
}

const props = withDefaults(
  defineProps<{
    modelValue?: string | null
    vendor?: string
    mode?: 'provider' | 'model'
    /** 仅模型模式使用：所属厂商级参数，用于展示继承值 */
    inheritedParams?: string | null
  }>(),
  {
    modelValue: '{}',
    vendor: 'CUSTOM',
    mode: 'provider',
    inheritedParams: null
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
}>()

const dialogVisible = ref(false)

const emptyForm = (): ParamsForm => ({
  reasoningKey: '',
  reasoningMode: '',
  streamUsage: '',
  enableThinking: '',
  topK: null,
  extraRows: []
})

const form = reactive<ParamsForm>(emptyForm())
const inheritedForm = reactive<ParamsForm>(emptyForm())

function parseParams(raw?: string | null): ParsedParams {
  if (!raw || !raw.trim()) return {}
  try {
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? (parsed as ParsedParams) : {}
  } catch {
    return {}
  }
}

function toForm(data: ParsedParams): ParamsForm {
  const extraRows = Object.entries(data.extra || {}).map(([key, value]) => ({
    key,
    value: typeof value === 'string' ? JSON.stringify(value) : JSON.stringify(value ?? null)
  }))
  return {
    reasoningKey: typeof data.reasoningKey === 'string' ? data.reasoningKey : '',
    reasoningMode: typeof data.reasoningMode === 'string' ? data.reasoningMode.toUpperCase() : '',
    streamUsage: data.streamUsage === true ? 'true' : data.streamUsage === false ? 'false' : '',
    enableThinking: data.enableThinking === true ? 'true' : data.enableThinking === false ? 'false' : '',
    topK: typeof data.topK === 'number' ? data.topK : null,
    extraRows
  }
}

function parseExtraValue(raw: string): unknown {
  const text = raw.trim()
  if (!text) return ''
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}

function serializeForm(data: ParamsForm): string {
  const result: Record<string, unknown> = {}
  if (data.reasoningKey.trim()) result.reasoningKey = data.reasoningKey.trim()
  if (data.reasoningMode) result.reasoningMode = data.reasoningMode
  if (data.streamUsage) result.streamUsage = data.streamUsage === 'true'
  if (data.enableThinking) result.enableThinking = data.enableThinking === 'true'
  if (data.topK != null) result.topK = data.topK

  const extra: Record<string, unknown> = {}
  for (const row of data.extraRows) {
    const key = row.key.trim()
    if (!key) continue
    extra[key] = parseExtraValue(row.value)
  }
  if (Object.keys(extra).length) result.extra = extra

  return Object.keys(result).length ? JSON.stringify(result) : '{}'
}

function summaryOf(data: ParamsForm): SummaryItem[] {
  const items: SummaryItem[] = []
  if (data.reasoningKey.trim()) items.push({ key: 'reasoningKey', text: `思考字段 ${data.reasoningKey.trim()}` })
  if (data.reasoningMode) items.push({ key: 'reasoningMode', text: `口径 ${data.reasoningMode}` })
  if (data.streamUsage) {
    items.push({ key: 'streamUsage', text: `流式 usage ${data.streamUsage === 'true' ? '开' : '关'}` })
  }
  if (data.enableThinking) {
    items.push({ key: 'enableThinking', text: `深度思考 ${data.enableThinking === 'true' ? '开' : '关'}` })
  }
  if (data.topK != null) items.push({ key: 'topK', text: `topK ${data.topK}` })
  const extraCount = data.extraRows.filter((row) => row.key.trim()).length
  if (extraCount) items.push({ key: 'extra', text: `扩展参数 ${extraCount} 项` })
  return items
}

const currentForm = computed<ParamsForm>(() => toForm(parseParams(props.modelValue)))
const summaryItems = computed(() => summaryOf(currentForm.value))
const inheritedParsed = computed(() => parseParams(props.inheritedParams))
const inheritedItems = computed(() => summaryOf(toForm(inheritedParsed.value)))
const showDashscopeOnly = computed(() => props.vendor === 'DASHSCOPE')
const modePlaceholder = computed(() => {
  if (props.mode !== 'model') return '留空使用厂商默认'
  const inherited = inheritedParsed.value.reasoningMode
  return inherited ? `继承厂商：${inherited}` : '留空使用厂商默认'
})

function placeholderOf(field: 'reasoningKey', fallback: string) {
  if (props.mode === 'model') {
    const inherited = inheritedParsed.value[field]
    if (inherited) return `继承厂商：${inherited}`
  }
  return fallback
}

function inheritLabel(field: '流式回传 usage' | '深度思考', defaultText: string) {
  if (props.mode === 'model') {
    const inherited = field === '流式回传 usage'
      ? inheritedParsed.value.streamUsage
      : inheritedParsed.value.enableThinking
    if (inherited === true) return `继承厂商（${defaultText}）`
    if (inherited === false) return '继承厂商（关闭）'
  }
  return '继承厂商默认 / 不覆盖'
}

function openDialog() {
  Object.assign(form, emptyForm())
  Object.assign(form, toForm(parseParams(props.modelValue)))
  Object.assign(inheritedForm, emptyForm())
  Object.assign(inheritedForm, toForm(inheritedParsed.value))
  dialogVisible.value = true
}

function addExtraRow() {
  form.extraRows.push({ key: '', value: '' })
}

function removeExtraRow(index: number) {
  form.extraRows.splice(index, 1)
}

function applyChanges() {
  emit('update:modelValue', serializeForm(form))
  dialogVisible.value = false
}

// 弹窗未打开时外部值变化（如切换厂商重置草稿）同步一下，避免按钮摘要延后
watch(
  () => props.modelValue,
  () => {
    if (!dialogVisible.value) {
      Object.assign(form, toForm(parseParams(props.modelValue)))
    }
  }
)
</script>

<style scoped>
.vendor-params-editor {
  width: 100%;
}

.summary-line {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.summary-tags,
.inherit-tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.muted {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

.hint {
  margin-top: 4px;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  line-height: 1.5;
}

.params-form :deep(.el-form-item) {
  margin-bottom: 18px;
}

.extra-list {
  width: 100%;
}

.extra-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
</style>