package com.youyu.auth.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * Auth 领域国际化键值常量
 * <p>
 * 继承 {@link BaseI18nKey}，扩展 auth 模块专属的国际化 key。
 * 对应的翻译文件为 {@code messages-auth*.properties}。
 */
public class AuthI18nKey extends BaseI18nKey {

    // ==================== 登录校验相关 ====================
    /** 设备唯一标识不能为空 */
    public static final String AUTH_LOGIN_DEVICE_UNIQUE_ID_REQUIRED = "auth.login.deviceUniqueId.required";

    /** 终端类型不能为空 */
    public static final String AUTH_LOGIN_CLIENT_TYPE_REQUIRED = "auth.login.clientType.required";

    /** 不支持的终端类型 */
    public static final String AUTH_LOGIN_CLIENT_TYPE_INVALID = "auth.login.clientType.invalid";

    /** 登录类型不能为空 */
    public static final String AUTH_LOGIN_LOGIN_TYPE_REQUIRED = "auth.login.loginType.required";

    /** 不支持的登录类型 */
    public static final String AUTH_LOGIN_LOGIN_TYPE_INVALID = "auth.login.loginType.invalid";

    /** 账号不能为空 */
    public static final String AUTH_LOGIN_CREDENTIAL_REQUIRED = "auth.login.credential.required";

    /** 密码不能为空 */
    public static final String AUTH_LOGIN_PASSWORD_REQUIRED = "auth.login.password.required";

    /** 验证码不能为空 */
    public static final String AUTH_LOGIN_VERIFY_CODE_REQUIRED = "auth.login.verifyCode.required";

    // ==================== 字段校验 ====================
    /** 角色ID不能为空 */
    public static final String AUTH_ROLE_ID_REQUIRED = "auth.role.id.required";
    /** 用户身份ID不能为空 */
    public static final String AUTH_IDENTITY_ID_REQUIRED = "auth.identity.id.required";
    /** 用户ID不能为空 */
    public static final String AUTH_USER_ID_REQUIRED = "auth.user.id.required";
    /** 用户类型不能为空 */
    public static final String AUTH_USER_TYPE_REQUIRED = "auth.user.type.required";
    /** userIdentityId 或 (userId + userType) 必须提供其一 */
    public static final String AUTH_IDENTITY_OR_PAIR_REQUIRED = "auth.identity.or.pair.required";
    /** 设备ID不能为空 */
    public static final String AUTH_DEVICE_ID_REQUIRED = "auth.device.id.required";
    /** 原密码不能为空 */
    public static final String AUTH_PASSWORD_OLD_REQUIRED = "auth.password.old.required";
    /** 新密码不能为空 */
    public static final String AUTH_PASSWORD_NEW_REQUIRED = "auth.password.new.required";
    /** 菜单名称不能为空 */
    public static final String AUTH_MENU_NAME_REQUIRED = "auth.menu.name.required";
    /** 菜单类型不能为空 */
    public static final String AUTH_MENU_TYPE_REQUIRED = "auth.menu.type.required";
    /** 菜单归属取值非法 */
    public static final String AUTH_MENU_SCOPE_INVALID = "auth.menu.scope.invalid";
    /** 角色编码不能为空 */
    public static final String AUTH_ROLE_CODE_REQUIRED = "auth.role.code.required";
    /** 角色名称不能为空 */
    public static final String AUTH_ROLE_NAME_REQUIRED = "auth.role.name.required";
    /** 商户ID不能为空 */
    public static final String AUTH_MERCHANT_ID_REQUIRED = "auth.merchant.id.required";
    /** refreshToken 不能为空 */
    public static final String AUTH_REFRESH_TOKEN_REQUIRED = "auth.refresh.token.required";

    // ==================== 登录 ====================
    /** 用户名或密码错误 */
    public static final String AUTH_LOGIN_BAD_CREDENTIALS = "auth.login.bad.credentials";
    /** 登录失败次数过多，账号已临时锁定 */
    public static final String AUTH_LOGIN_LOCKED = "auth.login.locked";
    /** 账号已被禁用（含原因） */
    public static final String AUTH_LOGIN_DISABLED_REASON = "auth.login.disabled.reason";
    /** 设备未登录或已失效 */
    public static final String AUTH_LOGIN_DEVICE_INVALID = "auth.login.device.invalid";

    // ==================== 密码 ====================
    /** 新密码不能与当前密码相同 */
    public static final String AUTH_PASSWORD_SAME = "auth.password.same";
    /** 新密码不能与最近使用过的密码相同 */
    public static final String AUTH_PASSWORD_REUSED = "auth.password.reused";
    /** 原密码错误 */
    public static final String AUTH_PASSWORD_OLD_MISMATCH = "auth.password.old.mismatch";

    // ==================== 菜单 ====================
    /** 无效的菜单类型值 */
    public static final String AUTH_MENU_TYPE_INVALID = "auth.menu.type.invalid";
    /** 菜单下存在子菜单，无法删除 */
    public static final String AUTH_MENU_HAS_CHILDREN = "auth.menu.has.children";
    /** 菜单不存在 */
    public static final String AUTH_MENU_NOT_FOUND = "auth.menu.not.found";
    /** 角色不存在 */
    public static final String AUTH_ROLE_NOT_FOUND = "auth.role.not.found";
    /** 用户身份不存在 */
    public static final String AUTH_IDENTITY_NOT_FOUND = "auth.identity.not.found";
    /** 用户不存在 */
    public static final String AUTH_USER_NOT_FOUND = "auth.user.not.found";
    /** 商户功能上限至少保留一个菜单 */
    public static final String AUTH_MERCHANT_MENU_KEEP_ONE = "auth.merchant.menu.keep.one";
    /** 菜单不在可配置范围内 */
    public static final String AUTH_MENU_OUT_OF_CONFIGURABLE = "auth.menu.out.of.configurable";
    /** 平台自身不是可配置的商户 */
    public static final String AUTH_MERCHANT_NOT_CONFIGURABLE = "auth.merchant.not.configurable";

    // ==================== 角色 ====================
    /** 商户只能创建员工角色 */
    public static final String AUTH_ROLE_MERCHANT_STAFF_ONLY = "auth.role.merchant.staff.only";
    /** 角色编码已存在 */
    public static final String AUTH_ROLE_CODE_EXISTS = "auth.role.code.exists";
    /** 角色编码为系统保留 */
    public static final String AUTH_ROLE_CODE_RESERVED = "auth.role.code.reserved";
    /** 角色的用户类型创建后不可修改 */
    public static final String AUTH_ROLE_USER_TYPE_IMMUTABLE = "auth.role.user.type.immutable";
    /** 系统内置角色不可删除 */
    public static final String AUTH_ROLE_BUILTIN_NOT_DELETABLE = "auth.role.builtin.not.deletable";
    /** 角色已被用户使用，无法删除 */
    public static final String AUTH_ROLE_IN_USE = "auth.role.in.use";
    /** 不能给员工分配非员工角色 */
    public static final String AUTH_ROLE_ASSIGN_STAFF_ONLY = "auth.role.assign.staff.only";
    /** 不能分配其他商户的角色 */
    public static final String AUTH_ROLE_ASSIGN_OTHER_MERCHANT = "auth.role.assign.other.merchant";
    /** 商户主账号角色只能由开通过程分配 */
    public static final String AUTH_ROLE_OWNER_ONBOARDING_ONLY = "auth.role.owner.onboarding.only";
    /** 不能分配超出自身权限的角色 */
    public static final String AUTH_ROLE_ASSIGN_BEYOND_SELF = "auth.role.assign.beyond.self";
    /** 无权操作其他商户的角色 */
    public static final String AUTH_ROLE_FORBIDDEN_OTHER_MERCHANT = "auth.role.forbidden.other.merchant";
    /** 无权查看其他商户的角色 */
    public static final String AUTH_ROLE_VIEW_OTHER_MERCHANT = "auth.role.view.other.merchant";
    /** 商户ID非法 */
    public static final String AUTH_ROLE_MERCHANT_ID_INVALID = "auth.role.merchant.id.invalid";
    /** 主账号身份与商户不匹配 */
    public static final String AUTH_ROLE_OWNER_MERCHANT_MISMATCH = "auth.role.owner.merchant.mismatch";
    /** 主账号身份不存在 */
    public static final String AUTH_ROLE_OWNER_IDENTITY_NOT_FOUND = "auth.role.owner.identity.not.found";
    /** 平台角色不允许按商户维度清理 */
    public static final String AUTH_ROLE_PLATFORM_NO_CLEANUP = "auth.role.platform.no.cleanup";
    /** 当前上下文没有商户归属 */
    public static final String AUTH_ROLE_NO_MERCHANT_CONTEXT = "auth.role.no.merchant.context";
    /** 角色已禁用 */
    public static final String AUTH_ROLE_DISABLED = "auth.role.disabled";
    /** 不能修改自己的角色 */
    public static final String AUTH_ROLE_SELF_MODIFY_FORBIDDEN = "auth.role.self.modify.forbidden";

    // ==================== 角色菜单 ====================
    /** 系统内置角色的菜单权限不可修改 */
    public static final String AUTH_ROLE_MENU_BUILTIN_LOCKED = "auth.role.menu.builtin.locked";
    /** 不能给该角色授予越界菜单 */
    public static final String AUTH_ROLE_MENU_OUT_OF_SCOPE = "auth.role.menu.out.of.scope";
    /** 菜单的目标用户类型与角色不一致 */
    public static final String AUTH_ROLE_MENU_TYPE_MISMATCH = "auth.role.menu.type.mismatch";
    /** 超出该商户可用功能范围 */
    public static final String AUTH_ROLE_MENU_BEYOND_CAP = "auth.role.menu.beyond.cap";
    /** 不能授予自己未拥有的菜单权限 */
    public static final String AUTH_ROLE_MENU_NOT_OWNED = "auth.role.menu.not.owned";

    // ==================== 用户身份 ====================
    /** 用户名已存在 */
    public static final String AUTH_USERNAME_EXISTS = "auth.username.exists";
    /** 手机号已注册 */
    public static final String AUTH_PHONE_EXISTS = "auth.phone.exists";
    /** 邮箱已注册 */
    public static final String AUTH_EMAIL_EXISTS = "auth.email.exists";
    /** 用户名不能为空 */
    public static final String AUTH_IDENTITY_USERNAME_REQUIRED = "auth.identity.username.required";
    /** 用户名长度必须在 {0}-{1} 之间 */
    public static final String AUTH_IDENTITY_USERNAME_SIZE = "auth.identity.username.size";
    /** 密码不能为空 */
    public static final String AUTH_IDENTITY_PASSWORD_REQUIRED = "auth.identity.password.required";
    /** 业务用户ID必须大于0 */
    public static final String AUTH_IDENTITY_BIZ_USER_ID_POSITIVE = "auth.identity.biz.user.id.positive";
    /** 业务用户ID已绑定 */
    public static final String AUTH_IDENTITY_BIZ_USER_ID_BOUND = "auth.identity.biz.user.id.bound";
    /** 用户已被禁用 */
    public static final String AUTH_IDENTITY_DISABLED = "auth.identity.disabled";
    /** 用户已处于禁用状态 */
    public static final String AUTH_IDENTITY_ALREADY_DISABLED = "auth.identity.already.disabled";
    /** 用户已处于启用状态 */
    public static final String AUTH_IDENTITY_ALREADY_ENABLED = "auth.identity.already.enabled";

    // ==================== 用户角色 ====================
    /** 无权查看其他商户用户的角色 */
    public static final String AUTH_USER_ROLE_VIEW_OTHER_MERCHANT = "auth.user.role.view.other.merchant";
    /** 只能给员工身份分配角色 */
    public static final String AUTH_USER_ROLE_STAFF_ONLY = "auth.user.role.staff.only";

    // ==================== 外部调用 ====================
    /** 调用用户服务失败 */
    public static final String AUTH_USER_SERVICE_CALL_FAILED = "auth.user.service.call.failed";
    /** 创建用户失败 */
    public static final String AUTH_USER_SERVICE_CREATE_FAILED = "auth.user.service.create.failed";

    // ==================== 登录模式配置 ====================
    /** MAX 模式的设备数量必须大于0 */
    public static final String AUTH_LOGIN_MODE_MAX_INVALID = "auth.login.mode.max.invalid";
    /** 无效的 MAX 模式配置: {0} */
    public static final String AUTH_LOGIN_MODE_MAX_CONFIG_INVALID = "auth.login.mode.max.config.invalid";
    /** 无效的登录模式: {0} */
    public static final String AUTH_LOGIN_MODE_INVALID = "auth.login.mode.invalid";

    // ==================== 短信验证码 ====================
    /** 短信验证码功能未开启 */
    public static final String AUTH_SMS_DISABLED = "auth.sms.disabled";
    /** 手机号不能为空 */
    public static final String AUTH_SMS_PHONE_REQUIRED = "auth.sms.phone.required";
    /** 手机号格式不正确: {0} */
    public static final String AUTH_SMS_PHONE_INVALID = "auth.sms.phone.invalid";
    /** 验证码发送过于频繁，请 {0} 秒后再试 */
    public static final String AUTH_SMS_SEND_TOO_FREQUENT = "auth.sms.send.too.frequent";
    /** 验证码已失效，请重新获取 */
    public static final String AUTH_SMS_CODE_EXPIRED = "auth.sms.code.expired";
    /** 验证码不正确 */
    public static final String AUTH_SMS_CODE_INVALID = "auth.sms.code.invalid";
    /** 验证码错误次数过多，请 {0} 分钟后再试 */
    public static final String AUTH_SMS_CODE_LOCKED = "auth.sms.code.locked";

    // ==================== 平台权限 ====================
    /** 仅平台员工可查看登录日志 */
    public static final String AUTH_LOGIN_LOG_PLATFORM_ONLY = "auth.login.log.platform.only";
    /** 仅平台员工可管理在线用户 */
    public static final String AUTH_ONLINE_USER_PLATFORM_ONLY = "auth.online.user.platform.only";

}