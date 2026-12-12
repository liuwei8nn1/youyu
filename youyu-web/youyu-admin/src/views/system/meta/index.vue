<template>
  <div class="meta-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>通用配置</span>
          <div class="actions">
            <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
            <el-button v-permission="'meta:create'" type="primary" :icon="Plus" @click="handleAdd">新增配置</el-button>
          </div>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="这里是「你自己的配置」：没配的项自动继承平台默认值。"
        description="不想用某项（而不是改用默认值）请把状态改成禁用 —— 删除等于回到继承默认。平台默认值在「平台运营 → 默认配置」维护。"
        style="margin-bottom: 12px"
      />

      <el-form :inline="true" class="search-form">
        <el-form-item label="配置类型">
          <el-select v-model="query.metaType" placeholder="全部" clearable style="width: 180px" @change="handleQuery">
            <el-option v-for="item in metaTypeOptions" :key="item.value" :label="item.label" :value="Number(item.value)" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="query.name" placeholder="模糊匹配" clearable style="width: 180px" @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="records" border stripe>
        <el-table-column label="配置类型" min-width="200">
          <template #default="{ row }">
            <span>{{ typeLabel(row.metaType) }}</span>
            <span class="muted">（{{ row.name }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
              {{ row.status === 1 ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="180">
          <template #default="{ row }">{{ row.updateTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'meta:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button v-permission="'meta:delete'" type="danger" link :icon="Delete" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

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

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="配置类型" prop="metaType">
          <!-- 类型创建后不可改：换类型请删了重建（白名单封闭，避免同一条记录被改成另一种语义） -->
          <el-select v-model="form.metaType" :disabled="isEdit" placeholder="请选择" style="width: 100%">
            <el-option v-for="item in metaTypeOptions" :key="item.value" :label="item.label" :value="Number(item.value)" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="展示用名称" />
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
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Delete, Edit, Plus, Refresh } from '@element-plus/icons-vue'
import {
  createMetaConfig,
  deleteMetaConfig,
  getMetaConfigDetail,
  pageMetaConfigs,
  updateMetaConfig,
  type MetaConfig,
  type MetaConfigSaveRequest
} from '@/api/meta'
import { useEnumOptions } from '@/composables/useEnumOptions'

const { options: metaTypeOptions } = useEnumOptions('metaType', 'basics')

const loading = ref(false)
const records = ref<MetaConfig[]>([])
const total = ref(0)
const placeholder = '{"phone":"400-000-0000","email":"support@example.com"}'

const query = reactive({
  page: 1,
  pageSize: 10,
  metaType: undefined as number | undefined,
  name: ''
})

/** 类型的中文名走枚举元数据，未命中时回退枚举常量名 */
function typeLabel(metaType: number) {
  const hit = metaTypeOptions.value.find((item) => Number(item.value) === metaType)
  return hit?.label || String(metaType)
}

async function load() {
  loading.value = true
  try {
    const res = await pageMetaConfigs({
      page: query.page,
      pageSize: query.pageSize,
      metaType: query.metaType,
      name: query.name || undefined
    })
    records.value = res.data.list ?? []
    total.value = res.data.total ?? 0
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  query.page = 1
  load()
}

function handleReset() {
  query.metaType = undefined
  query.name = ''
  query.page = 1
  load()
}

function handleSizeChange() {
  query.page = 1
  load()
}

// ==================== 新增 / 编辑 ====================

const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const isEdit = ref(false)
const currentId = ref<number | null>(null)
const formRef = ref<FormInstance>()

/** 表单模型：metaType 允许「未选」，由 required 规则拦住；提交前再收窄成 number */
interface MetaForm {
  metaType?: number
  name: string
  status: number
  value: string
}

const createEmptyForm = (): MetaForm => ({
  metaType: undefined,
  name: '',
  status: 1,
  value: ''
})

const form = reactive<MetaForm>(createEmptyForm())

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
  metaType: [{ required: true, message: '请选择配置类型', trigger: 'change' }],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }],
  value: [{ validator: validateJson, trigger: 'blur' }]
}

function handleAdd() {
  isEdit.value = false
  currentId.value = null
  dialogTitle.value = '新增配置'
  Object.assign(form, createEmptyForm())
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

async function handleEdit(row: MetaConfig) {
  // 列表不返回值，先取详情再开弹窗，避免弹窗先闪一屏空表单
  const res = await getMetaConfigDetail(row.id)
  isEdit.value = true
  currentId.value = row.id
  dialogTitle.value = '编辑配置'
  Object.assign(form, {
    metaType: res.data.metaType,
    name: res.data.name,
    status: res.data.status,
    value: res.data.value
  })
  dialogVisible.value = true
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  // 校验已保证选了类型，这里只是把可选类型收窄成 number
  if (form.metaType === undefined) return

  const payload: MetaConfigSaveRequest = {
    metaType: form.metaType,
    name: form.name,
    status: form.status,
    value: form.value
  }

  submitLoading.value = true
  try {
    if (isEdit.value && currentId.value !== null) {
      await updateMetaConfig(currentId.value, payload)
    } else {
      await createMetaConfig(payload)
      query.page = 1
    }
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await load()
  } finally {
    submitLoading.value = false
  }
}

async function handleDelete(row: MetaConfig) {
  try {
    await ElMessageBox.confirm(
      `删除后「${typeLabel(row.metaType)}」会回到「继承平台默认值」。如果只是不想用，请改为禁用状态。`,
      '删除配置',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMetaConfig(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    // 请求层已统一提示，这里只避免未处理的 Promise
    console.error('删除配置失败:', error)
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

.actions {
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

.muted {
  color: var(--el-text-color-placeholder);
  font-size: 13px;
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
