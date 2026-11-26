/**
 * 头像解析：把后端返回的 avatar 值转成可以放进 `<img src>` 的地址。
 *
 * 后端 `avatar` 可能是三种东西：
 * 1. `builtin:xxx` —— 内置头像，前端本地资源（后端不知道前端部署路径，硬拼 URL 会在换部署时失效）；
 * 2. 带令牌的 http/data 地址 —— 用户上传的头像，直接用；
 * 3. 空 —— 显示默认头像。
 *
 * 放在这里而不是写在页面里：以后用户列表、评论等地方展示头像都要走同一套映射，
 * 否则 `builtin:default` 会以字符串形式显示成裂图。
 */

/** 内置头像前缀，与后端 `UserProfileApplicationService#BUILTIN_AVATAR_PREFIX` 保持一致 */
const BUILTIN_PREFIX = 'builtin:'

/**
 * 默认头像（内联 SVG data URI）。
 * 用 data URI 而不是图片文件：省一次请求、不会因为资源路径变动而 404，
 * 也不需要在 nginx 上单独配静态目录。
 */
const DEFAULT_AVATAR =
  'data:image/svg+xml;charset=utf-8,' +
  encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 80 80">' +
      '<rect width="80" height="80" fill="#e5e7eb"/>' +
      '<circle cx="40" cy="31" r="14" fill="#9ca3af"/>' +
      '<path d="M13 76c0-14.9 12.1-27 27-27s27 12.1 27 27z" fill="#9ca3af"/>' +
      '</svg>'
  )

/**
 * 内置头像表：key 是后端白名单里的编码（`youyu.user.avatar.builtin-codes`）。
 * 目前只有 default；要加可选头像时在这里补键，并同步后端白名单。
 */
const BUILTIN_AVATARS: Record<string, string> = {
  default: DEFAULT_AVATAR
}

/**
 * 解析头像地址。
 *
 * @param raw 后端返回的 avatar 原值（可能是 builtin 编码、URL 或空）
 * @returns 可直接用于 `<img src>` / `<el-avatar :src>` 的地址；未知值退回默认头像
 */
export function resolveAvatar(raw?: string | null): string {
  if (!raw) {
    return DEFAULT_AVATAR
  }
  if (raw.startsWith(BUILTIN_PREFIX)) {
    return BUILTIN_AVATARS[raw.slice(BUILTIN_PREFIX.length)] ?? DEFAULT_AVATAR
  }
  return raw
}

export { DEFAULT_AVATAR }
