package com.youyu.user.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * user 领域国际化键值常量
 * <p>
 * 继承 {@link BaseI18nKey}，扩展 dept / employee / merchant / post / user / address 六个域的 key。
 */
public class UserI18nKey extends BaseI18nKey {

    // ==================== 部门 ====================
    /** 部门编码已存在 */
    public static final String DEPT_CODE_EXISTS = "dept.code.exists";
    /** 部门下存在子部门，无法删除 */
    public static final String DEPT_HAS_CHILDREN = "dept.has.children";
    /** 部门下存在员工，无法删除 */
    public static final String DEPT_HAS_EMPLOYEES = "dept.has.employees";
    /** 部门名称不能为空 */
    public static final String DEPT_NAME_REQUIRED = "dept.name.required";
    /** 部门编码不能为空 */
    public static final String DEPT_CODE_REQUIRED = "dept.code.required";
    /** 部门ID不能为空 */
    public static final String DEPT_ID_REQUIRED = "dept.id.required";
    /** 部门编码只允许大写字母、数字和下划线 */
    public static final String DEPT_CODE_FORMAT_INVALID = "dept.code.format.invalid";

    // ==================== 员工 ====================
    /** 查询员工角色失败 */
    public static final String EMPLOYEE_ROLE_QUERY_FAILED = "employee.role.query.failed";
    /** 商户主账号的角色不可修改 */
    public static final String EMPLOYEE_OWNER_ROLE_IMMUTABLE = "employee.owner.role.immutable";
    /** 商户主账号不可删除 */
    public static final String EMPLOYEE_OWNER_NOT_DELETABLE = "employee.owner.not.deletable";
    /** 员工ID不能为空 */
    public static final String EMPLOYEE_ID_REQUIRED = "employee.id.required";
    /** 员工状态只能为 0 或 1 */
    public static final String EMPLOYEE_STATUS_INVALID = "employee.status.invalid";
    /** 记录不存在或不属于当前商户 */
    public static final String EMPLOYEE_NOT_FOUND = "employee.not.found";
    /** 部门不存在 */
    public static final String DEPARTMENT_NOT_FOUND = "department.not.found";
    /** 上级部门不存在 */
    public static final String DEPARTMENT_PARENT_NOT_FOUND = "department.parent.not.found";
    /** 部门不存在或不属于当前商户 */
    public static final String DEPARTMENT_NOT_IN_MERCHANT = "department.not.in.merchant";
    /** 岗位不存在或不属于当前商户 */
    public static final String POST_NOT_IN_MERCHANT = "post.not.in.merchant";
    /** 地址不存在 */
    public static final String ADDRESS_NOT_FOUND = "address.not.found";
    /** 商户主账号不可停用 */
    public static final String EMPLOYEE_OWNER_NOT_DISABLE = "employee.owner.not.disable";
    /** 删除登录账号失败 */
    public static final String EMPLOYEE_ACCOUNT_DELETE_FAILED = "employee.account.delete.failed";
    /** 主账号必须归属于某个商户 */
    public static final String EMPLOYEE_OWNER_MERCHANT_REQUIRED = "employee.owner.merchant.required";

    // ==================== 员工导入 ====================
    /** 导入数据不能为空 */
    public static final String EMPLOYEE_IMPORT_EMPTY = "employee.import.empty";
    /** 单次导入条数超限 */
    public static final String EMPLOYEE_IMPORT_TOO_MANY = "employee.import.too.many";
    /** 导入数据存在空行 */
    public static final String EMPLOYEE_IMPORT_BLANK_ROW = "employee.import.blank.row";
    /** 导入失败（系统原因，技术细节不进返回体） */
    public static final String EMPLOYEE_IMPORT_ROW_FAILED = "employee.import.row.failed";

    // ==================== 商户 ====================
    /** 商户编码已存在 */
    public static final String MERCHANT_CODE_EXISTS = "merchant.code.exists";
    /** 平台自身不是可删除的商户 */
    public static final String MERCHANT_PLATFORM_NOT_DELETABLE = "merchant.platform.not.deletable";
    /** 商户不存在 */
    public static final String MERCHANT_NOT_FOUND = "merchant.not.found";
    /** 无权查询商户列表 */
    public static final String MERCHANT_LIST_FORBIDDEN = "merchant.list.forbidden";
    /** 顾客不属于任何商户 */
    public static final String MERCHANT_CUSTOMER_NO_MERCHANT = "merchant.customer.no.merchant";
    /** 仅平台员工可执行该操作 */
    public static final String MERCHANT_PLATFORM_STAFF_ONLY_ACTION = "merchant.platform.staff.only.action";
    /** 动作：开通商户 */
    public static final String MERCHANT_ACTION_ONBOARD = "merchant.action.onboard";
    /** 动作：变更商户营业状态 */
    public static final String MERCHANT_ACTION_CHANGE_STATUS = "merchant.action.change.status";
    /** 动作：删除商户 */
    public static final String MERCHANT_ACTION_DELETE = "merchant.action.delete";
    /** 商户ID不能为空 */
    public static final String MERCHANT_ID_REQUIRED = "merchant.id.required";
    /** 无权访问该商户 */
    public static final String MERCHANT_ACCESS_FORBIDDEN = "merchant.access.forbidden";
    /** 无权访问其他商户的数据 */
    public static final String MERCHANT_OTHER_DATA_FORBIDDEN = "merchant.other.data.forbidden";
    /** 请先登录 */
    public static final String MERCHANT_LOGIN_REQUIRED = "merchant.login.required";
    /** 商户名称不能为空 */
    public static final String MERCHANT_NAME_REQUIRED = "merchant.name.required";
    /** 商户编码不能为空 */
    public static final String MERCHANT_CODE_REQUIRED = "merchant.code.required";
    /** 商户编码只允许大写字母、数字和下划线 */
    public static final String MERCHANT_CODE_FORMAT_INVALID = "merchant.code.format.invalid";
    /** 联系电话格式不正确 */
    public static final String MERCHANT_CONTACT_PHONE_INVALID = "merchant.contact.phone.invalid";

    // ==================== 商户开通 ====================
    /** 仅平台员工可开通商户 */
    public static final String MERCHANT_ONBOARDING_PLATFORM_ONLY = "merchant.onboarding.platform.only";
    /** 主账号用户名已存在 */
    public static final String MERCHANT_ONBOARDING_OWNER_USERNAME_EXISTS = "merchant.onboarding.owner.username.exists";
    /** 主账号手机号已被注册 */
    public static final String MERCHANT_ONBOARDING_OWNER_PHONE_REGISTERED = "merchant.onboarding.owner.phone.registered";
    /** 主账号邮箱已被注册 */
    public static final String MERCHANT_ONBOARDING_OWNER_EMAIL_REGISTERED = "merchant.onboarding.owner.email.registered";
    /** 开通商户失败 */
    public static final String MERCHANT_ONBOARDING_FAILED = "merchant.onboarding.failed";
    /** 创建主账号身份失败 */
    public static final String MERCHANT_ONBOARDING_IDENTITY_FAILED = "merchant.onboarding.identity.failed";
    /** 初始化商户角色失败 */
    public static final String MERCHANT_ONBOARDING_ROLE_FAILED = "merchant.onboarding.role.failed";
    /** 主账号用户名不能为空 */
    public static final String MERCHANT_OWNER_USERNAME_REQUIRED = "merchant.owner.username.required";
    /** 主账号初始密码不能为空 */
    public static final String MERCHANT_OWNER_PASSWORD_REQUIRED = "merchant.owner.password.required";
    /** 主账号手机号格式不正确 */
    public static final String MERCHANT_OWNER_PHONE_INVALID = "merchant.owner.phone.invalid";
    /** 主账号邮箱格式不正确 */
    public static final String MERCHANT_OWNER_EMAIL_INVALID = "merchant.owner.email.invalid";

    // ==================== 岗位 ====================
    /** 岗位编码已存在 */
    public static final String POST_CODE_EXISTS = "post.code.exists";
    /** 岗位已被员工引用，不能删除 */
    public static final String POST_IN_USE = "post.in.use";
    /** 岗位编码不能为空 */
    public static final String POST_CODE_REQUIRED = "post.code.required";
    /** 岗位名称不能为空 */
    public static final String POST_NAME_REQUIRED = "post.name.required";
    /** 岗位ID不能为空 */
    public static final String POST_ID_REQUIRED = "post.id.required";
    /** 岗位编码只允许字母、数字和下划线 */
    public static final String POST_CODE_FORMAT_INVALID = "post.code.format.invalid";

    // ==================== 用户 ====================
    /** 不支持的用户类型 */
    public static final String USER_TYPE_UNSUPPORTED = "user.type.unsupported";
    /** 未知用户类型 */
    public static final String USER_TYPE_UNKNOWN = "user.type.unknown";
    /** 用户名不能为空 */
    public static final String USER_USERNAME_REQUIRED = "user.username.required";
    /** 用户名已存在 */
    public static final String USER_USERNAME_EXISTS = "user.username.exists";
    /** 手机号已被注册 */
    public static final String USER_PHONE_REGISTERED = "user.phone.registered";
    /** 邮箱已被注册 */
    public static final String USER_EMAIL_REGISTERED = "user.email.registered";
    /** 用户ID必须大于0 */
    public static final String USER_ID_POSITIVE = "user.id.positive";
    /** 手机号格式不正确 */
    public static final String USER_PHONE_INVALID = "user.phone.invalid";
    /** 邮箱格式不正确 */
    public static final String USER_EMAIL_INVALID = "user.email.invalid";
    /** 用户资料不存在 */
    public static final String USER_PROFILE_NOT_FOUND = "user.profile.not.found";
    /** 生日不能晚于今天 */
    public static final String USER_BIRTHDAY_FUTURE = "user.birthday.future";

    // ==================== 头像 ====================
    /** 不支持的默认头像 */
    public static final String USER_AVATAR_UNSUPPORTED = "user.avatar.unsupported";
    /** 不支持的头像格式 */
    public static final String USER_AVATAR_FORMAT_UNSUPPORTED = "user.avatar.format.unsupported";
    /** 头像文件不存在或不属于当前用户 */
    public static final String USER_AVATAR_NOT_FOUND = "user.avatar.not.found";
    /** 头像校验失败 */
    public static final String USER_AVATAR_VERIFY_FAILED = "user.avatar.verify.failed";

    // ==================== 收货地址 ====================
    /** 无权操作此地址 */
    public static final String ADDRESS_FORBIDDEN = "address.forbidden";
    /** 收货人姓名不能为空 */
    public static final String ADDRESS_RECEIVER_REQUIRED = "address.receiver.required";
    /** 收货人手机号格式不正确 */
    public static final String ADDRESS_PHONE_INVALID = "address.phone.invalid";
    /** 省份不能为空 */
    public static final String ADDRESS_PROVINCE_REQUIRED = "address.province.required";
    /** 城市不能为空 */
    public static final String ADDRESS_CITY_REQUIRED = "address.city.required";
    /** 区县不能为空 */
    public static final String ADDRESS_DISTRICT_REQUIRED = "address.district.required";
    /** 详细地址不能为空 */
    public static final String ADDRESS_DETAIL_REQUIRED = "address.detail.required";
    /** 地址ID不能为空 */
    public static final String ADDRESS_ID_REQUIRED = "address.id.required";
    /** 收货人电话不能为空 */
    public static final String ADDRESS_PHONE_REQUIRED = "address.phone.required";

}
