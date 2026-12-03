<template>
  <div class="message-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>消息管理</span>
          <el-button v-permission="'message:create'" type="primary" :icon="Plus" @click="handleAdd">
            新建消息
          </el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="类型">
          <el-select v-model="query.messageKind" placeholder="全部" clearable style="width: 120px">
            <el-option
              v-for="item in messageKindOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 120px">
            <el-option
              v-for="item in messageStatusOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="目标用户">
          <el-select v-model="query.targetUserType" placeholder="全部" clearable style="width: 120px">
            <el-option label="顾客" :value="1" />
            <el-option label="员工" :value="2" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题">
          <el-input
            v-model="query.title"
            placeholder="标题关键字"
            clearable
            style="width: 180px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="records" border stripe>
        <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
        <el-table-column label="类型" width="90">
          <template #default="{ row }">
            <el-tag :type="row.messageKind === 1 ? 'warning' : 'primary'" size="small">
              {{ enumLabel(messageKindOptions, row.messageKind) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="分类" width="110">
          <template #default="{ row }">{{ enumLabel(messageCategoryOptions, row.category) }}</template>
        </el-table-column>
        <el-table-column label="目标" width="80">
          <template #default="{ row }">{{ row.targetUserType === 1 ? '顾客' : '员工' }}</template>
        </el-table-column>
        <el-table-column label="受众" min-width="160">
          <template #default="{ row }">
            <span>{{ enumLabel(audienceTypeOptions, row.audienceType) }}</span>
            <span v-if="audienceSummary(row)" class="audience-summary">{{ audienceSummary(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">
              {{ enumLabel(messageStatusOptions, row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="发布时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.publishTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status !== 2"
              v-permission="'message:update'"
              type="primary"
              link
              @click="handleEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-if="row.status === 0"
              v-permission="'message:publish'"
              type="success"
              link
              @click="handlePublish(row)"
            >
              发布
            </el-button>
            <el-button
              v-if="row.status === 1"
              v-permission="'message:withdraw'"
              type="warning"
              link
              @click="handleWithdraw(row)"
            >
              撤回
            </el-button>
            <el-button
              v-if="row.status === 0"
              v-permission="'message:delete'"
              type="danger"
              link
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :page-sizes="[10, 20, 50, 100]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        style="margin-top: 16px; justify-content: flex-end"
        @size-change="handleQuery"
        @current-change="load"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="680px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="类型" prop="messageKind">
          <el-radio-group v-model="form.messageKind" :disabled="isEdit">
            <el-radio
              v-for="item in messageKindOptions"
              :key="item.value"
              :value="Number(item.value)"
            >
              {{ item.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="分类" prop="category">
          <el-select v-model="form.category" style="width: 220px">
            <el-option
              v-for="item in messageCategoryOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" maxlength="128" show-word-limit placeholder="请输入标题" />
        </el-form-item>
        <el-form-item label="正文" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="6"
            placeholder="请输入正文（纯文本）"
          />
        </el-form-item>
        <el-form-item label="目标用户" prop="targetUserType">
          <el-radio-group v-model="form.targetUserType" :disabled="isEdit" @change="onTargetChange">
            <el-radio :value="2">员工</el-radio>
            <el-radio :value="1">顾客</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="受众" prop="audienceType">
          <el-select
            v-model="form.audienceType"
            style="width: 220px"
            :disabled="isEdit && !isDraft"
            @change="onAudienceChange"
          >
            <el-option
              v-for="item in audienceTypeOptionsForTarget"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.audienceType === 2" label="接收角色" prop="audienceValue">
          <el-select
            v-model="form.audienceValue"
            multiple
            filterable
            :disabled="isEdit && !isDraft"
            placeholder="请选择角色"
            style="width: 100%"
          >
            <el-option
              v-for="role in roleOptions"
              :key="role.id"
              :label="role.roleName"
              :value="String(role.id)"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.audienceType === 3" label="接收商户" prop="audienceValue">
          <el-select
            v-model="form.audienceValue"
            multiple
            filterable
            :disabled="isEdit && !isDraft"
            placeholder="请选择商户"
            style="width: 100%"
          >
            <el-option
              v-for="merchant in merchantOptions"
              :key="merchant.id"
              :label="merchant.merchantName"
              :value="merchant.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="动作" prop="actionType">
          <el-radio-group v-model="form.actionType">
            <el-radio
              v-for="item in actionTypeOptionsForForm"
              :key="item.value"
              :value="Number(item.value)"
            >
              {{ item.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.actionType === 2" label="跳转地址" prop="linkUrl">
          <el-input v-model="form.linkUrl" placeholder="https://..." />
        </el-form-item>
        <el-form-item label="失效时间">
          <el-date-picker
            v-model="form.expireTime"
            type="datetime"
            placeholder="永久有效（不选）"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 220px"
          />
        </el-form-item>
        <el-form-item label="置顶">
          <el-switch v-model="form.pinned" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import {
  createMessage,
  updateMessage,
  publishMessage,
  withdrawMessage,
  deleteMessage,
  getMessageList,
  getAdminMessageDetail,
  type MessagePayload
} from '@/api/message'
import { getRoleList } from '@/api/role'
import { getMerchantOptions, type MerchantOption } from '@/api/merchant'
import { useEnumOptions } from '@/composables/useEnumOptions'
import type { EnumOption, Message, Role } from '@/types'

const { options: messageKindOptions } = useEnumOptions('messageKind', 'basics')
const { options: messageStatusOptions } = useEnumOptions('messageStatus', 'basics')
const { options: messageCategoryOptions } = useEnumOptions('messageCategory', 'basics')
const { options: audienceTypeOptions } = useEnumOptions('audienceType', 'basics')
const { options: actionTypeOptions } = useEnumOptions('actionType', 'basics')

const roleOptions = ref<Role[]>([])
const merchantOptions = ref<MerchantOption[]>([])

const records = ref<Message[]>([])
const total = ref(0)
const loading = ref(false)

const query = reactive({
  page: 1,
  pageSize: 10,
  messageKind: null as number | null,
  status: null as number | null,
  targetUserType: null as number | null,
  title: ''
})

const enumLabel = (options: EnumOption[], value?: number) =>
  options.find((o) => Number(o.value) === value)?.label ?? '-'

const statusTagType = (status: number) => (status === 0 ? 'info' : status === 1 ? 'success' : 'danger')

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

/** 受众取值存的是角色 ID 而不是编码：编码只在商户内唯一，按编码会跨店命中 */
const roleNameOf = (id: string) =>
  roleOptions.value.find((r) => String(r.id) === String(id))?.roleName ?? `角色#${id}`
const merchantNameOf = (id: string) =>
  merchantOptions.value.find((m) => String(m.id) === String(id))?.merchantName ?? `商户#${id}`

/** 受众取值摘要（角色 / 商户名），用于列表直出 */
const audienceSummary = (row: Message) => {
  if (!row.audienceValue || row.audienceValue.length === 0) return ''
  if (row.audienceType === 2) return row.audienceValue.map(roleNameOf).join('、')
  if (row.audienceType === 3) return row.audienceValue.map(merchantNameOf).join('、')
  return ''
}

const load = async () => {
  loading.value = true
  try {
    const res = await getMessageList({
      page: query.page,
      pageSize: query.pageSize,
      messageKind: query.messageKind,
      status: query.status,
      targetUserType: query.targetUserType,
      title: query.title || undefined
    })
    records.value = res.data.list
    total.value = res.data.total
  } catch (error) {
    console.error('加载消息列表失败:', error)
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.page = 1
  load()
}

const handleReset = () => {
  query.messageKind = null
  query.status = null
  query.targetUserType = null
  query.title = ''
  handleQuery()
}

// ============ 弹窗表单 ============
const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const isEdit = ref(false)
const currentId = ref<string | null>(null)
const formRef = ref<FormInstance>()

const createEmptyForm = () => ({
  messageKind: 1,
  category: 1,
  title: '',
  content: '',
  targetUserType: 2,
  audienceType: 1,
  audienceValue: [] as string[],
  actionType: 1,
  linkUrl: '',
  expireTime: '' as string,
  pinned: 0
})

const form = reactive(createEmptyForm())

/** 当前编辑行是否为草稿（已发布则锁定受众字段） */
const isDraft = ref(true)

const formRules: FormRules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入正文', trigger: 'blur' }],
  audienceType: [{ required: true, message: '请选择受众', trigger: 'change' }],
  audienceValue: [
    {
      validator: (_rule, value: string[], callback) => {
        if ((form.audienceType === 2 || form.audienceType === 3) && (!value || value.length === 0)) {
          callback(new Error('请选择接收对象'))
          return
        }
        callback()
      },
      trigger: 'change'
    }
  ],
  linkUrl: [
    {
      validator: (_rule, value: string, callback) => {
        if (form.actionType === 2 && !value) {
          callback(new Error('请填写跳转地址'))
          return
        }
        if (value && !/^https?:\/\//i.test(value)) {
          callback(new Error('跳转地址仅支持 http/https 链接'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}

/** 「需确认」后端一期不支持，表单不展示，避免选了新建报错、编辑却成功 */
const actionTypeOptionsForForm = computed(() =>
  actionTypeOptions.value.filter((o) => Number(o.value) !== 3)
)

/** 员工受众可选全体 / 角色 / 商户；顾客受众一期仅全体 */
const audienceTypeOptionsForTarget = computed(() => {
  if (form.targetUserType === 1) {
    return audienceTypeOptions.value.filter((o) => Number(o.value) === 1)
  }
  return audienceTypeOptions.value.filter((o) => [1, 2, 3].includes(Number(o.value)))
})

const resetForm = () => {
  Object.assign(form, createEmptyForm())
  isDraft.value = true
  formRef.value?.clearValidate()
}

const onTargetChange = () => {
  form.audienceType = 1
  form.audienceValue = []
}

const onAudienceChange = () => {
  form.audienceValue = []
}

const handleAdd = () => {
  isEdit.value = false
  currentId.value = null
  dialogTitle.value = '新建消息'
  resetForm()
  dialogVisible.value = true
}

const editLoading = ref(false)

const handleEdit = async (row: Message) => {
  if (editLoading.value) return
  editLoading.value = true
  try {
    // 列表接口不返回正文：先把详情取回来，再打开弹窗，避免异步回填覆盖用户刚输入的内容
    const res = await getAdminMessageDetail(row.id)
    isEdit.value = true
    currentId.value = row.id
    isDraft.value = row.status === 0
    dialogTitle.value = row.status === 0 ? '编辑消息' : '编辑消息（受众已发布，不可修改）'
    Object.assign(form, {
      messageKind: row.messageKind,
      category: row.category,
      title: row.title,
      content: res.data.content ?? '',
      targetUserType: row.targetUserType,
      audienceType: row.audienceType,
      audienceValue: row.audienceValue ? [...row.audienceValue] : [],
      actionType: row.actionType,
      linkUrl: row.linkUrl || '',
      expireTime: row.expireTime || '',
      pinned: row.pinned ?? 0
    })
    dialogVisible.value = true
  } catch (error) {
    console.error('加载消息详情失败:', error)
    ElMessage.error('加载消息详情失败')
  } finally {
    editLoading.value = false
  }
}

const buildPayload = (): MessagePayload => ({
  id: currentId.value ?? undefined,
  messageKind: form.messageKind,
  category: form.category,
  title: form.title,
  content: form.content,
  targetUserType: form.targetUserType,
  audienceType: form.audienceType,
  audienceValue: form.audienceType === 1 ? undefined : [...form.audienceValue],
  actionType: form.actionType,
  linkUrl: form.actionType === 2 ? form.linkUrl : undefined,
  pinned: form.pinned,
  expireTime: form.expireTime || undefined
})

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (isEdit.value && currentId.value) {
      await updateMessage(buildPayload())
      ElMessage.success('更新成功')
    } else {
      await createMessage(buildPayload())
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    load()
  } catch (error) {
    console.error('保存消息失败:', error)
  } finally {
    submitLoading.value = false
  }
}

const handlePublish = async (row: Message) => {
  try {
    await ElMessageBox.confirm(`确定发布消息「${row.title}」吗？发布后目标受众立即可见。`, '提示', {
      confirmButtonText: '发布',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await publishMessage(row.id)
    ElMessage.success('发布成功')
    load()
  } catch (error) {
    if (error !== 'cancel') console.error('发布消息失败:', error)
  }
}

const handleWithdraw = async (row: Message) => {
  try {
    await ElMessageBox.confirm(`确定撤回消息「${row.title}」吗？撤回后受众不可见。`, '警告', {
      confirmButtonText: '撤回',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await withdrawMessage(row.id)
    ElMessage.success('撤回成功')
    load()
  } catch (error) {
    if (error !== 'cancel') console.error('撤回消息失败:', error)
  }
}

const handleDelete = async (row: Message) => {
  try {
    await ElMessageBox.confirm(`确定删除草稿「${row.title}」吗？删除后不可恢复。`, '警告', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await deleteMessage(row.id)
    ElMessage.success('删除成功')
    load()
  } catch (error) {
    if (error !== 'cancel') console.error('删除消息失败:', error)
  }
}

const loadOptions = async () => {
  try {
    const [roles, merchants] = await Promise.all([getRoleList(), getMerchantOptions()])
    roleOptions.value = roles.data || []
    merchantOptions.value = merchants.data.list || []
  } catch (error) {
    console.error('加载角色/商户下拉失败:', error)
  }
}

onMounted(() => {
  loadOptions()
  load()
})
</script>

<style scoped lang="scss">
.message-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .search-form {
    margin-bottom: 16px;
  }

  .audience-summary {
    margin-left: 6px;
    color: var(--el-text-color-secondary);
  }
}
</style>
