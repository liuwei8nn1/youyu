import request from '@/utils/request'

/**
 * 文件上传与访问
 * <p>
 * 上传三段式：`presign` 拿地址与令牌 → `PUT` 传字节 → `confirm` 回传令牌校验发布。
 * 本地存储与对象存储共用同一套顺序，页面层只需要调用 {@link uploadFile}。
 * <p>
 * 两条分支的唯一区别：
 * - `direct=true`（对象存储直连）：绝对地址，必须裸发，不能携带任何自定义头；
 * - `direct=false`（自家网关）：走 request 封装，签名 / 登录态 / 401 刷新全部自动。
 * <p>
 * 访问地址带有效期令牌，可直接用于 `<img src>`，过期后调 {@link getFileUrl} 重新获取。
 */

export interface FilePresignRequest {
  fileName: string
  fileSize?: number
  businessType?: string
}

export interface FilePresignVO {
  fileId: string
  /** 上传令牌，confirm 时需要回传 */
  token: string
  uploadUrl: string
  method: string
  contentType: string
  direct: boolean
  expireAt: number
}

export interface FileInfo {
  fileId: string
  /** 带令牌的访问地址，有过期时间 */
  fileUrl: string
  fileName: string
  fileSize: number
  contentType: string
  businessType: string
}

export interface FileUrlInfo {
  fileId: string
  url: string
  expireAt: number
}

/** 申请上传地址与令牌 */
export function presign(data: FilePresignRequest) {
  return request<FilePresignVO>({ url: '/basics/file/presign', method: 'post', data })
}

/** 确认上传（服务端校验并发布） */
export function confirmFile(token: string) {
  return request<FileInfo>({ url: '/basics/file/confirm', method: 'post', data: { token } })
}

/** 换取单个文件的访问地址（带有效期） */
export function getFileUrl(fileId: string) {
  return request<FileUrlInfo>({ url: '/basics/file/url', method: 'get', params: { fileId } })
}

/** 批量换取访问地址（列表页/富文本回显） */
export function getFileUrls(fileIds: string[]) {
  return request<FileUrlInfo[]>({ url: '/basics/file/urls', method: 'post', data: { fileIds } })
}

/**
 * 删除文件（逻辑删除，仅解除引用，物理文件由服务端在保留期后回收）。
 *
 * 只用于「确认没有其他业务对象引用」的场景，例如换头像后释放旧图；
 * 一对多的附件（相册、多图详情）不要顺手删。
 */
export function deleteFile(fileId: string) {
  return request<void>({ url: '/basics/file', method: 'post', params: { fileId } })
}

/**
 * 上传文件：presign → 上传字节 → confirm，返回文件信息（含 fileId 与访问地址）。
 * 上传动作由 presign 返回的 method 决定（本地中转 POST / 对象存储直传 PUT）。
 *
 * @param file         浏览器 File（来自 input 或拖拽）
 * @param businessType 业务类型，同时作为存储目录（avatar / product / export ...）
 */
export async function uploadFile(file: File, businessType: string): Promise<FileInfo> {
  const presigned = await presign({
    fileName: file.name,
    fileSize: file.size,
    businessType
  })
  const slot = presigned.data

  if (slot.direct) {
    // 对象存储直连：裸 fetch，只带 Content-Type。
    // 不能带 Authorization / YY-* 头——预签名会失配，CORS 预检也会挂。
    const resp = await fetch(slot.uploadUrl, {
      method: slot.method || 'PUT',
      headers: { 'Content-Type': slot.contentType },
      body: file
    })
    if (!resp.ok) {
      throw new Error(`上传失败（${resp.status}）`)
    }
  } else {
    // 自家网关：复用 request 封装（签名、登录态、401 刷新）。
    // baseURL 置空 —— uploadUrl 已是 /api/basics/... 完整路径，不能再拼一次 /api。
    // timeout 置 0 —— 默认 15s 对大文件必然超时。
    await request<void>({
      url: slot.uploadUrl,
      method: slot.method || 'POST',
      data: file,
      headers: { 'Content-Type': slot.contentType },
      baseURL: '',
      timeout: 0
    })
  }

  const confirmed = await confirmFile(slot.token)
  return confirmed.data
}
