package com.youyu.basics.domain.file;

/**
 * 上传槽位的存储实现返回值。
 * <p>
 * 槽位信息（目标路径、归属、限制、有效期）已随 presign 落库，不再进令牌；
 * 本对象只剩「客户端该用什么动作发这次上传」这一件事。
 *
 * @param fileId    文件ID
 * @param uploadUrl 客户端可直接上传的地址（本地为网关地址，对象存储为预签名地址）
 * @param direct    true=第三方直连（裸发，不能带任何自定义头）
 * @param method    上传动作：本地中转为 {@code POST}（项目 HTTP 方法规范），
 *                  对象存储直传为 {@code PUT}（由 S3 协议决定）
 */
public record UploadSlot(Long fileId, String uploadUrl, boolean direct, String method) {
}
