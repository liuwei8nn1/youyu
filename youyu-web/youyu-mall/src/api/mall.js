import http from './http'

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
 * 查询进行中 / 即将开始的秒杀活动（公开接口）
 */
export function fetchSeckills() {
  return http.get('/seckill/public/list')
}
