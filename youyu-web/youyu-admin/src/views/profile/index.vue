<template>
  <div class="profile-page">
    <el-card v-loading="loading">
      <template #header>
        <div class="card-header">
          <span>个人中心</span>
          <span class="hint">头像与资料将同步到你的账号信息</span>
        </div>
      </template>

      <el-form ref="formRef" :model="form" label-width="90px" class="profile-form">
        <el-form-item label="头像">
          <div class="avatar-block">
            <el-upload
              :show-file-list="false"
              :before-upload="beforeAvatarUpload"
              accept="image/png,image/jpeg,image/gif,image/webp"
            >
              <div class="avatar-wrapper" v-loading="uploading">
                <el-avatar :size="80" :src="avatarUrl">
                  <el-icon><Plus /></el-icon>
                </el-avatar>
                <div class="avatar-mask">更换</div>
              </div>
            </el-upload>
            <div class="avatar-tip">支持 png / jpg / gif / webp，选择后可裁剪为正方形</div>
          </div>
        </el-form-item>

        <el-form-item label="用户名">
          <el-input :model-value="username" disabled placeholder="-" />
        </el-form-item>

        <el-form-item label="昵称">
          <el-input v-model="form.nickname" maxlength="32" show-word-limit placeholder="请输入昵称" />
        </el-form-item>

        <el-form-item label="手机号">
          <el-input v-model="form.phone" maxlength="11" placeholder="请输入手机号" />
        </el-form-item>

        <el-form-item label="邮箱">
          <el-input v-model="form.email" placeholder="请输入邮箱" />
        </el-form-item>

        <el-form-item label="性别">
          <el-radio-group v-model="form.gender">
            <el-radio :value="1">男</el-radio>
            <el-radio :value="2">女</el-radio>
            <el-radio :value="0">保密</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="生日">
          <el-date-picker
            v-model="form.birthday"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择日期"
            :disabled-date="(d: Date) => d.getTime() > Date.now()"
          />
        </el-form-item>

        <el-form-item label="个性签名">
          <el-input
            v-model="form.signature"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="介绍一下自己"
          />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
          <el-button @click="loadProfile">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 头像裁剪 -->
    <el-dialog v-model="cropVisible" title="裁剪头像" width="560px" :close-on-click-modal="false">
      <div class="cropper-box">
        <vue-cropper
          v-if="cropImg"
          ref="cropperRef"
          :img="cropImg"
          :auto-crop="true"
          :fixed-number="[1, 1]"
          :center-box="true"
          :info="false"
          :can-move-box="true"
          :auto-crop-width="300"
          :auto-crop-height="300"
          output-type="png"
        />
      </div>
      <template #footer>
        <el-button @click="cropVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="handleCropConfirm">确定并上传</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { VueCropper } from 'vue-cropper'
import 'vue-cropper/dist/index.css'
import { getUserProfile, saveUserProfile, type SaveUserProfilePayload } from '@/api/userProfile'
import { deleteFile, uploadFile } from '@/api/file'
import { resolveAvatar } from '@/utils/avatar'

const loading = ref(false)
const saving = ref(false)
const uploading = ref(false)

const username = ref('')
/** 头像展示地址（带有效期令牌的 URL） */
const avatarUrl = ref('')

/** 待裁剪图片（dataURL） */
const cropImg = ref('')
const cropVisible = ref(false)
const cropperRef = ref()

/**
 * 加载时头像的原始值（fileId 或 builtin 编码）。
 * <p>
 * 用来判断"这次是否换了头像"，换成功后释放旧文件 —— 不释放的话每个用户的历史头像
 * 会一直占着服务端的累计容量配额（旧记录仍是 PUBLISHED）。
 */
const originalAvatar = ref<string | undefined>(undefined)

/**
 * 表单里的 avatar 存的是「文件ID」，不是 URL。
 * <p>
 * 后端返回的 `avatar` 是带过期时间的访问地址，写回库会在一小时后失效，
 * 所以提交时必须用 `avatarFileId` 对应的新上传 fileId。
 * 初始为 undefined 表示「没有换过头像」，提交时就不带这个字段，避免覆盖原值。
 */
const form = reactive<SaveUserProfilePayload & { avatar?: string }>({
  nickname: '',
  avatar: undefined,
  email: '',
  phone: '',
  gender: 0,
  birthday: '',
  signature: ''
})

async function loadProfile() {
  loading.value = true
  try {
    const res = await getUserProfile()
    const p = res.data
    username.value = p.username || ''
    // 后端可能返回 builtin:xxx（内置头像）或带令牌的 URL，统一由 resolveAvatar 映射
    avatarUrl.value = resolveAvatar(p.avatar)
    form.nickname = p.nickname || ''
    form.email = p.email || ''
    form.phone = p.phone || ''
    form.gender = p.gender ?? 0
    form.birthday = p.birthday || ''
    form.signature = p.signature || ''
    // 关键：表单里带的是 fileId，不是 URL
    form.avatar = p.avatarFileId || undefined
    originalAvatar.value = p.avatarFileId || undefined
  } catch (e) {
    ElMessage.error((e as Error).message || '加载资料失败')
  } finally {
    loading.value = false
  }
}

/**
 * 拦截 el-upload 的自动上传，改为弹窗裁剪。
 * <p>
 * 返回 false 后 el-upload 不会再发起请求，这里只把图片读成 dataURL 交给裁剪组件。
 * 原图放宽到 5MB（裁剪后产物通常只有几十 KB，最终大小由后端上限兜底）。
 */
function beforeAvatarUpload(file: File) {
  if (!file.type.startsWith('image/')) {
    ElMessage.error('只能上传图片文件')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('原图不能超过 5MB')
    return false
  }
  const reader = new FileReader()
  reader.onload = () => {
    cropImg.value = reader.result as string
    cropVisible.value = true
  }
  reader.onerror = () => ElMessage.error('读取图片失败')
  reader.readAsDataURL(file)
  return false
}

/** 裁剪结果（Blob）→ 上传文件服务 → 记录 fileId */
function handleCropConfirm() {
  const cropper = cropperRef.value
  if (!cropper) {
    return
  }
  cropper.getCropBlob(async (blob: Blob) => {
    if (!blob || blob.size === 0) {
      ElMessage.error('裁剪失败，请重试')
      return
    }
    uploading.value = true
    try {
      const file = new File([blob], `avatar-${Date.now()}.png`, { type: 'image/png' })
      const info = await uploadFile(file, 'avatar')
      form.avatar = info.fileId
      avatarUrl.value = info.fileUrl
      cropVisible.value = false
      ElMessage.success('头像已上传，记得点保存')
    } catch (e) {
      ElMessage.error((e as Error).message || '头像上传失败')
    } finally {
      uploading.value = false
    }
  })
}

async function handleSave() {
  saving.value = true
  try {
    await saveUserProfile({ ...form })
    // 换了头像才释放旧文件（保存成功之后，失败不能删）
    await releasePreviousAvatar()
    ElMessage.success('保存成功')
    await loadProfile()
  } catch (e) {
    ElMessage.error((e as Error).message || '保存失败')
  } finally {
    saving.value = false
  }
}

/**
 * 释放被替换掉的旧头像文件。
 * <p>
 * 只处理「纯数字 = fileId」的情况：builtin 编码是内置资源，没有文件可删。
 * 删除失败（比如旧文件早已不在）不影响保存结果，静默忽略 —— 它只是回收磁盘，
 * 不是业务前置条件。
 */
async function releasePreviousAvatar() {
  const previous = originalAvatar.value
  if (!previous || previous === form.avatar || !/^\d+$/.test(previous)) {
    return
  }
  try {
    await deleteFile(previous)
  } catch {
    // 旧文件已被回收 / 不属于当前用户，都可以忽略
  }
}

onMounted(loadProfile)
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.profile-form {
  max-width: 560px;
}

.avatar-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.avatar-wrapper {
  position: relative;
  cursor: pointer;
  border-radius: 50%;
  overflow: hidden;
  width: 80px;
  height: 80px;
}

.avatar-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 12px;
  background: rgb(0 0 0 / 45%);
  opacity: 0;
  transition: opacity 0.2s;
}

.avatar-wrapper:hover .avatar-mask {
  opacity: 1;
}

.avatar-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.cropper-box {
  width: 100%;
  height: 360px;
  background: #f5f7fa;
}
</style>
