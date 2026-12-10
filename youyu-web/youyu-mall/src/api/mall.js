import http from './request'

// ==================== 商品 ====================

/**
 * 分页查询上架商品（公开接口）
 */
export function fetchProducts({ page = 1, pageSize = 40, keyword = '' } = {}) {
  return http.get('/product/public/list', {
    params: {
      page,
      pageSize,
      keyword: keyword || undefined
    }
  })
}

/**
 * 查询上架商品详情（公开接口）
 */
export function fetchProductDetail(productId) {
  return http.get('/product/public/detail', { params: { productId } })
}

// ==================== 秒杀 ====================

/**
 * 查询进行中 / 即将开始的秒杀活动（公开接口）
 */
export function fetchSeckills() {
  return http.get('/seckill/public/list')
}

/**
 * 发起秒杀（需登录）
 */
export function buySeckill(payload) {
  return http.post('/seckill/seckill', payload)
}

// ==================== 登录 / 注册 ====================

export function login(payload) {
  return http.post('/auth/sso/login', payload)
}

/**
 * 发送登录短信验证码（网关 Mock，码在服务端日志里）
 * 成功返回 { resendAfterSeconds }，失败 429 时 error.bizExt.retryAfterSeconds 带剩余秒数
 */
export function sendSmsCode(phone) {
  return http.post('/auth/sms/send', { phone })
}

export function register(payload) {
  return http.post('/auth/register', payload)
}

export function logout() {
  return http.post('/auth/sso/logout')
}

// ==================== 收货地址 ====================

export function fetchAddresses() {
  return http.get('/user/profile/address')
}

export function addAddress(payload) {
  return http.post('/user/profile/address', payload)
}

export function setDefaultAddress(addressId) {
  return http.post('/user/profile/setDefaultAddress', null, { params: { addressId } })
}

// ==================== 订单与支付 ====================

export function createOrder(payload) {
  return http.post('/orders/create', payload)
}

export function fetchOrder(orderId, { silent = false } = {}) {
  return http.get('/orders/detail', { params: { orderId }, silent })
}

export function payOrder(orderId) {
  return http.post('/orders/pay', null, { params: { orderId } })
}
