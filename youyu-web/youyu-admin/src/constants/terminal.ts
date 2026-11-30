/**
 * 当前端上报的终端类型（与后端 `TerminalType` 对齐）
 * <p>
 * 只有端自己知道它是电脑网页、手机网页还是小程序 —— UA 判不出来
 * （小程序固定在微信 webview 里、iPad 会伪装成 Mac、F12 还能切设备模式）。
 * 服务端只把它用于展示与统计，不做登录策略；将来要做策略需要配合网关注入的场景头交叉校验。
 */
export const CLIENT_TYPE_WEB_PC = 'WEB_PC'

/** 管理后台固定按「电脑网页」上报 */
export const CLIENT_TYPE = CLIENT_TYPE_WEB_PC
