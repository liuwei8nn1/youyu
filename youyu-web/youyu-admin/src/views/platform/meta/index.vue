<template>
  <div class="meta-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>默认配置</span>
          <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="这里是「平台默认值」：商户自己没有配置该项时，读到的就是这里的值。"
        description="配置值必须是 JSON。平台自营（0 号商户）自己那份配置是独立的一份，不会被当成别人的默认值。"
        style="margin-bottom: 12px"
      />

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column label="配置类型" min-width="200">
          <template #default="{ row }">
            <span>{{ typeLabel(row.metaType) }}</span>
            <span class="muted">（{{ row.name }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="配置状态" width="110">
          <template #default="{ row }">
            <el-tag :type="row.configured ? 'success' : 'info'" size="small">
              {{ row.configured ? '已配置' : '未配置' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="启用状态" width="100">
          <template #default="{ row }">
            {{ row.configured ? (row.status === 1 ? '启用' : '禁用') : '-' }}
          </template>
        </el-table-column>
        <el-table-column label="默认值" min-width="260">
          <template #default="{ row }">
            <span class="value-text">{{ row.value || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="180">
          <template #default="{ row }">{{ row.updateTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'meta:default:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" title="编辑默认配置" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="配置类型">
          <span>{{ typeLabel(form.metaType) }}</span>
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="留空则取类型名" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="配置值" prop="value">
          <el-input
            v-model="form.value"
            type="textarea"
            :rows="10"
            spellcheck="false"
            :placeholder="placeholder"
            class="value-input"
          />
          <div class="hint">必须是 JSON，保存前会先校验格式；服务端还会按类型再校验一次字段。</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Edit, Refresh } from '@element-plus/icons-vue'
import { listMetaDefaults, saveMetaDefault, type MetaDefault } from '@/api/meta'
import { useEnumOptions } from '@/composables/useEnumOptions'

const { options: metaTypeOptions } = useEnumOptions('metaType', 'basics')

const loading = ref(false)
const rows = ref<MetaDefault[]>([])
const placeholder = '{"phone":"400-000-0000","email":"support@example.com"}'

/** 类型的中文名走枚举元数据，未命中时回退枚举常量名 */
function typeLabel(metaType: number) {
  const hit = metaTypeOptions.value.find((item) => Number(item.value) === metaType)
  return hit?.label || String(metaType)
}

async function load() {
  loading.value = true
  try {
    const res = await listMetaDefaults()
    rows.value = res.data || []
  } finally {
    loading.value = false
  }
}

// ==================== 编辑 ====================

const dialogVisible = ref(false)
const submitLoading = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  metaType: 0,
  name: '',
  status: 1,
  value: ''
})

/** JSON 格式在提交前先挡一次，避免「保存 → 服务端报错 → 再改」的往返 */
const validateJson = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (!value || !value.trim()) {
    callback(new Error('配置值不能为空'))
    return
  }
  try {
    const parsed = JSON.parse(value)
    if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
      callback(new Error('配置值必须是一个 JSON 对象'))
      return
    }
    callback()
  } catch {
    callback(new Error('配置值必须是合法 JSON'))
  }
}

const formRules: FormRules = {
  value: [{ validator: validateJson, trigger: 'blur' }]
}

function handleEdit(row: MetaDefault) {
  form.metaType = row.metaType
  // 未配置时后端给的是枚举常量名（CUSTOMER_SERVICE），预填中文类型名更适合直接保存
  form.name = row.configured && row.name ? row.name : typeLabel(row.metaType)
  form.status = row.status ?? 1
  form.value = row.value || '{\n  \n}'
  dialogVisible.value = true
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    await saveMetaDefault({
      metaType: form.metaType,
      name: form.name || undefined,
      status: form.status,
      value: form.value
    })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await load()
  } finally {
    submitLoading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.muted {
  color: var(--el-text-color-placeholder);
  font-size: 13px;
}

.value-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  word-break: break-all;
}

.value-input :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.hint {
  margin-top: 4px;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  line-height: 1.5;
}
</style>
