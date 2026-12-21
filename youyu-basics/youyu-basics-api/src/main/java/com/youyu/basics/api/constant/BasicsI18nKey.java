package com.youyu.basics.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * basics 领域国际化键值常量
 * <p>
 * 继承 {@link BaseI18nKey}，扩展 file / message 两个域的 key。
 * 对应文案在 {@code messages.properties}（英文）与 {@code messages_zh_CN.properties}（中文）。
 */
public class BasicsI18nKey extends BaseI18nKey {

    // ==================== 文件：上传 ====================
    /** 不支持的文件类型 */
    public static final String FILE_TYPE_UNSUPPORTED = "file.type.unsupported";
    /** 文件超过大小上限 */
    public static final String FILE_SIZE_EXCEEDED = "file.size.exceeded";
    /** 文件内容为空 */
    public static final String FILE_CONTENT_EMPTY = "file.content.empty";
    /** 非法的业务类型 */
    public static final String FILE_BUSINESS_TYPE_INVALID = "file.business.type.invalid";
    /** 待上传文件过多 */
    public static final String FILE_UPLOAD_PENDING_LIMIT = "file.upload.pending.limit";
    /** 创建上传会话失败 */
    public static final String FILE_UPLOAD_SESSION_CREATE_FAILED = "file.upload.session.create.failed";
    /** 接收上传内容失败 */
    public static final String FILE_UPLOAD_CONTENT_RECEIVE_FAILED = "file.upload.content.receive.failed";
    /** 上传会话不存在或已过期 */
    public static final String FILE_UPLOAD_SESSION_NOT_FOUND = "file.upload.session.not.found";
    /** 无权操作该上传会话 */
    public static final String FILE_UPLOAD_SESSION_FORBIDDEN = "file.upload.session.forbidden";
    /** 上传会话已过期 */
    public static final String FILE_UPLOAD_SESSION_EXPIRED = "file.upload.session.expired";

    // ==================== 文件：记录与访问 ====================
    /** 文件不存在 */
    public static final String FILE_NOT_FOUND = "file.not.found";
    /** 文件记录更新失败 */
    public static final String FILE_RECORD_UPDATE_FAILED = "file.record.update.failed";
    /** 文件记录保存失败 */
    public static final String FILE_RECORD_SAVE_FAILED = "file.record.save.failed";
    /** 读取文件失败 */
    public static final String FILE_READ_FAILED = "file.read.failed";
    /** 归属用户不能为空 */
    public static final String FILE_OWNER_REQUIRED = "file.owner.required";
    /** 无权访问该文件 */
    public static final String FILE_ACCESS_FORBIDDEN = "file.access.forbidden";
    /** 导出文件落库失败 */
    public static final String FILE_EXPORT_PERSIST_FAILED = "file.export.persist.failed";
    /** 存储空间已满 */
    public static final String FILE_STORAGE_FULL = "file.storage.full";
    /** 存储空间不足 */
    public static final String FILE_STORAGE_INSUFFICIENT = "file.storage.insufficient";
    /** 文件ID不能为空 */
    public static final String FILE_ID_REQUIRED = "file.id.required";
    /** 非法的文件ID */
    public static final String FILE_ID_INVALID = "file.id.invalid";

    // ==================== 文件：存储层 ====================
    /** 文件未上传或已过期 */
    public static final String FILE_UPLOAD_NOT_FOUND = "file.upload.not.found";
    /** 读取上传文件失败 */
    public static final String FILE_UPLOAD_READ_FAILED = "file.upload.read.failed";
    /** 文件发布失败 */
    public static final String FILE_PUBLISH_FAILED = "file.publish.failed";
    /** 文件存储失败 */
    public static final String FILE_STORE_FAILED = "file.store.failed";
    /** 非法的存储路径 */
    public static final String FILE_STORAGE_PATH_INVALID = "file.storage.path.invalid";
    /** 读取文件头失败 */
    public static final String FILE_HEAD_READ_FAILED = "file.head.read.failed";
    /** 对象存储模式不支持服务端中转上传 */
    public static final String FILE_UPLOAD_RELAY_UNSUPPORTED = "file.upload.relay.unsupported";
    /** 同步存储必须提供内容长度 */
    public static final String FILE_STORE_LENGTH_REQUIRED = "file.store.length.required";
    /** 文件内容与扩展名不符 */
    public static final String FILE_CONTENT_TYPE_MISMATCH = "file.content.type.mismatch";
    /** 文件内容含不安全标记 */
    public static final String FILE_CONTENT_UNSAFE = "file.content.unsafe";

    // ==================== 文件：令牌 ====================
    /** 文件令牌生成失败 */
    public static final String FILE_TOKEN_CREATE_FAILED = "file.token.create.failed";
    /** 文件令牌缺失 */
    public static final String FILE_TOKEN_MISSING = "file.token.missing";
    /** 文件令牌格式非法 */
    public static final String FILE_TOKEN_FORMAT_INVALID = "file.token.format.invalid";
    /** 文件令牌无效或已篡改 */
    public static final String FILE_TOKEN_INVALID = "file.token.invalid";
    /** 文件令牌类型不符 */
    public static final String FILE_TOKEN_TYPE_MISMATCH = "file.token.type.mismatch";
    /** 文件令牌载荷不完整 */
    public static final String FILE_TOKEN_PAYLOAD_INCOMPLETE = "file.token.payload.incomplete";
    /** 文件下载地址已过期 */
    public static final String FILE_DOWNLOAD_URL_EXPIRED = "file.download.url.expired";
    /** 访问地址有效期必须大于 0 秒 */
    public static final String FILE_URL_TTL_POSITIVE = "file.url.ttl.positive";
    /** 访问地址有效期超过上限 */
    public static final String FILE_URL_TTL_EXCEEDED = "file.url.ttl.exceeded";

    // ==================== 文件：短链 ====================
    /** 短链不存在或已失效 */
    public static final String FILE_SHORTLINK_NOT_FOUND = "file.shortlink.not.found";
    /** 短链生成失败 */
    public static final String FILE_SHORTLINK_CREATE_FAILED = "file.shortlink.create.failed";
    /** 无权操作该短链 */
    public static final String FILE_SHORTLINK_FORBIDDEN = "file.shortlink.forbidden";
    /** 短链已过期 */
    public static final String FILE_SHORTLINK_EXPIRED = "file.shortlink.expired";
    /** 短链有效期必须大于 0 秒 */
    public static final String FILE_SHORTLINK_TTL_POSITIVE = "file.shortlink.ttl.positive";
    /** 短链有效期超过上限 */
    public static final String FILE_SHORTLINK_TTL_EXCEEDED = "file.shortlink.ttl.exceeded";

    // ==================== 下载记录 ====================
    /** 下载记录不存在 */
    public static final String DOWNLOAD_RECORD_NOT_FOUND = "download.record.not.found";
    /** 下载记录已成功，不允许重复回写 */
    public static final String DOWNLOAD_RECORD_ALREADY_SUCCESS = "download.record.already.success";
    /** 下载记录状态不允许标记成功 */
    public static final String DOWNLOAD_RECORD_STATUS_SUCCESS_NOT_ALLOWED = "download.record.status.success.not.allowed";
    /** 下载记录已成功，不允许标记失败 */
    public static final String DOWNLOAD_RECORD_SUCCESS_FAIL_NOT_ALLOWED = "download.record.success.fail.not.allowed";

    // ==================== 通用配置（meta） ====================
    /** 不支持的配置领域 */
    public static final String META_DOMAIN_INVALID = "meta.domain.invalid";
    /** 仅平台员工可以维护平台默认配置 */
    public static final String META_DEFAULT_PLATFORM_ONLY = "meta.default.platform.only";

    // ==================== 消息：通用 ====================
    /** 消息ID不能为空 */
    public static final String MESSAGE_ID_REQUIRED = "message.id.required";
    /** 消息不存在 */
    public static final String MESSAGE_NOT_FOUND = "message.not.found";
    /** 消息不存在或已被删除 */
    public static final String MESSAGE_NOT_FOUND_OR_DELETED = "message.not.found.or.deleted";
    /** 消息不存在或无权查看 */
    public static final String MESSAGE_NOT_FOUND_OR_FORBIDDEN = "message.not.found.or.forbidden";
    /** 相同幂等键的消息已存在 */
    public static final String MESSAGE_IDEMPOTENT_DUPLICATE = "message.idempotent.duplicate";
    /** 仅平台员工可管理消息 */
    public static final String MESSAGE_PLATFORM_STAFF_ONLY = "message.platform.staff.only";

    // ==================== 消息：状态机 ====================
    /** 已撤回的消息不可编辑 */
    public static final String MESSAGE_WITHDRAWN_NOT_EDITABLE = "message.withdrawn.not.editable";
    /** 只有草稿状态才能发布 */
    public static final String MESSAGE_DRAFT_ONLY_PUBLISH = "message.draft.only.publish";
    /** 只有已发布状态才能撤回 */
    public static final String MESSAGE_PUBLISHED_ONLY_WITHDRAW = "message.published.only.withdraw";
    /** 只有草稿状态才能修改受众 */
    public static final String MESSAGE_DRAFT_ONLY_AUDIENCE = "message.draft.only.audience";
    /** 只有草稿状态的消息可执行该操作 */
    public static final String MESSAGE_DRAFT_ONLY = "message.draft.only";

    // ==================== 消息：内容校验 ====================
    /** 消息类型非法 */
    public static final String MESSAGE_KIND_INVALID = "message.kind.invalid";
    /** 业务分类非法 */
    public static final String MESSAGE_CATEGORY_INVALID = "message.category.invalid";
    /** 打开动作非法 */
    public static final String MESSAGE_ACTION_INVALID = "message.action.invalid";
    /** 需确认动作暂不支持 */
    public static final String MESSAGE_ACTION_CONFIRM_UNSUPPORTED = "message.action.confirm.unsupported";
    /** 跳转动作需填写跳转地址 */
    public static final String MESSAGE_LINK_REQUIRED = "message.link.required";
    /** 标题不能为空 */
    public static final String MESSAGE_TITLE_REQUIRED = "message.title.required";
    /** 正文不能为空 */
    public static final String MESSAGE_CONTENT_REQUIRED = "message.content.required";
    /** 失效时间必须晚于当前时间 */
    public static final String MESSAGE_EXPIRE_MUST_BE_FUTURE = "message.expire.must.be.future";
    /** 跳转地址格式非法 */
    public static final String MESSAGE_LINK_FORMAT_INVALID = "message.link.format.invalid";
    /** 跳转地址仅支持 http/https 链接 */
    public static final String MESSAGE_LINK_SCHEME_UNSUPPORTED = "message.link.scheme.unsupported";
    /** 字段长度超限 */
    public static final String MESSAGE_FIELD_TOO_LONG = "message.field.too.long";

    // ==================== 消息：受众 ====================
    /** 目标用户类型非法 */
    public static final String MESSAGE_TARGET_USER_TYPE_INVALID = "message.target.user.type.invalid";
    /** 受众类型非法 */
    public static final String MESSAGE_AUDIENCE_TYPE_INVALID = "message.audience.type.invalid";
    /** 该受众类型暂不支持 */
    public static final String MESSAGE_AUDIENCE_TYPE_UNSUPPORTED = "message.audience.type.unsupported";
    /** 指定角色仅适用于员工受众 */
    public static final String MESSAGE_AUDIENCE_ROLE_STAFF_ONLY = "message.audience.role.staff.only";
    /** 请选择接收角色 */
    public static final String MESSAGE_AUDIENCE_ROLE_REQUIRED = "message.audience.role.required";
    /** 指定角色的受众取值必须是角色ID */
    public static final String MESSAGE_AUDIENCE_ROLE_ID_INVALID = "message.audience.role.id.invalid";
    /** 指定商户仅适用于员工受众 */
    public static final String MESSAGE_AUDIENCE_MERCHANT_STAFF_ONLY = "message.audience.merchant.staff.only";
    /** 请选择接收商户 */
    public static final String MESSAGE_AUDIENCE_MERCHANT_REQUIRED = "message.audience.merchant.required";
    /** 顾客受众一期仅支持全体 */
    public static final String MESSAGE_AUDIENCE_CUSTOMER_ALL_ONLY = "message.audience.customer.all.only";

    // ==================== 消息：字段名 ====================
    /** 字段名：业务类型 */
    public static final String MESSAGE_FIELD_BIZ_TYPE = "message.field.biz.type";
    /** 字段名：业务单据ID */
    public static final String MESSAGE_FIELD_BIZ_ID = "message.field.biz.id";
    /** 字段名：幂等键 */
    public static final String MESSAGE_FIELD_IDEMPOTENT_KEY = "message.field.idempotent.key";
    /** 字段名：标题 */
    public static final String MESSAGE_FIELD_TITLE = "message.field.title";
    /** 字段名：跳转地址 */
    public static final String MESSAGE_FIELD_LINK_URL = "message.field.link.url";

    // ==================== 通用配置（meta） ====================
    /** 配置类型不能为空 */
    public static final String META_TYPE_REQUIRED = "meta.type.required";
    /** 不支持的配置类型 */
    public static final String META_TYPE_UNSUPPORTED = "meta.type.unsupported";
    /** 配置名称不能为空 */
    public static final String META_NAME_REQUIRED = "meta.name.required";
    /** 配置值不能为空 */
    public static final String META_VALUE_REQUIRED = "meta.value.required";
    /** 配置值必须是合法 JSON */
    public static final String META_VALUE_INVALID = "meta.value.invalid";
    /** 配置值超过大小上限 */
    public static final String META_VALUE_TOO_LARGE = "meta.value.too.large";
    /** 配置状态非法 */
    public static final String META_STATUS_INVALID = "meta.status.invalid";
    /** 配置不存在 */
    public static final String META_NOT_FOUND = "meta.not.found";
    /** 同商户下配置类型已存在 */
    public static final String META_ALREADY_EXISTS = "meta.already.exists";
    /** 配置ID不能为空 */
    public static final String META_ID_REQUIRED = "meta.id.required";
    /** 配置更新失败 */
    public static final String META_UPDATE_FAILED = "meta.update.failed";
    /** 配置删除失败 */
    public static final String META_DELETE_FAILED = "meta.delete.failed";
    /** 读取配置时商户ID不能为空 */
    public static final String META_MERCHANT_REQUIRED = "meta.merchant.required";

    // ==================== meta 枚举 / 值对象（api 侧，label 与值对象校验用） ====================
    /** 领域：基础服务 */
    public static final String META_DOMAIN_BASICS = "meta.domain.basics";
    /** 领域：AI 服务 */
    public static final String META_DOMAIN_AI = "meta.domain.ai";
    /** 类型：客服联系方式 */
    public static final String META_TYPE_CUSTOMER_SERVICE = "meta.type.customer.service";
    /** 客服联系方式至少填写一项 */
    public static final String META_TYPE_CUSTOMER_SERVICE_CONTACT_REQUIRED = "meta.type.customer.service.contact.required";
    /** 类型：AI 知识库检索调优 */
    public static final String META_TYPE_AI_KNOWLEDGE_RETRIEVE = "meta.type.ai.knowledge.retrieve";
    /** 配置类型仅允许平台默认层维护 */
    public static final String META_TYPE_DEFAULT_ONLY = "meta.type.default.only";
    /** 检索调优 TopK 越界 */
    public static final String META_TYPE_AI_KNOWLEDGE_RETRIEVE_TOPK_INVALID = "meta.type.ai.knowledge.retrieve.topk.invalid";
    /** 检索调优向量最大距离越界 */
    public static final String META_TYPE_AI_KNOWLEDGE_RETRIEVE_DISTANCE_INVALID = "meta.type.ai.knowledge.retrieve.distance.invalid";
    /** 检索调优单资料限条数越界 */
    public static final String META_TYPE_AI_KNOWLEDGE_RETRIEVE_MAX_PER_DOC_INVALID = "meta.type.ai.knowledge.retrieve.max.per.doc.invalid";
    /** 检索调优上下文字符预算越界 */
    public static final String META_TYPE_AI_KNOWLEDGE_RETRIEVE_CONTEXT_CHARS_INVALID = "meta.type.ai.knowledge.retrieve.context.chars.invalid";
    /** 检索调优停用词配置非法 */
    public static final String META_TYPE_AI_KNOWLEDGE_RETRIEVE_STOPWORDS_INVALID = "meta.type.ai.knowledge.retrieve.stopwords.invalid";

}