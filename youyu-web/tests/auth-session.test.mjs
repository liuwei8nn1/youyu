import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { createContext, SourceTextModule, SyntheticModule } from 'node:vm'
import test from 'node:test'

// 执行两端真实请求拦截器与状态仓库，只替换网络、签名和浏览器导航。
// 运行：node --experimental-vm-modules --test youyu-web/tests/auth-session.test.mjs
const adminRequire = createRequire(new URL('../youyu-admin/package.json', import.meta.url))
const ts = adminRequire('typescript')

async function harness(app, mode) {
  const root = new URL('../youyu-' + app + '/src/', import.meta.url)
  const require = createRequire(new URL('../package.json', root))
  const axios = require('axios')
  const vue = require('vue')
  const storage = new Map([
    ['accessToken', 'expired'],
    ['mallUser', JSON.stringify({ userId: '1', username: 'demo', userType: 1 })],
    ['userInfo', JSON.stringify({ userId: '1', username: 'demo', userType: 2 })]
  ])
  const localStorage = {
    getItem: key => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, String(value)),
    removeItem: key => storage.delete(key)
  }
  let refreshCalls = 0
  let initialCalls = 0
  let retries = 0
  let resets = 0
  let skewSynced = false
  let releaseRefresh
  const refreshGate = new Promise(resolve => { releaseRefresh = resolve })
  let releaseLate401
  const retryGate = new Promise(resolve => { releaseLate401 = resolve })
  const navigations = []
  const router = {
    currentRoute: { value: { path: '/shop', fullPath: '/shop' } },
    push: target => { navigations.push(target); return Promise.resolve() }
  }
  const response = (config, data) => ({ config, data, status: 200, statusText: 'OK', headers: {} })
  const unauthorized = config => Promise.reject(new axios.AxiosError('Unauthorized', 'ERR_BAD_REQUEST',
    config, null, { ...response(config, { code: '401001' }), status: 401 }))
  const context = createContext({ localStorage, URL, URLSearchParams, console })
  const modules = new Map()
  const synthetic = (id, values) => {
    const module = new SyntheticModule(Object.keys(values), function () {
      Object.entries(values).forEach(([key, value]) => this.setExport(key, value))
    }, { context, identifier: id })
    modules.set(id, module)
    return module
  }
  synthetic('axios', { default: {
    create(options) {
      const client = axios.create(options)
      client.defaults.adapter = async config => {
        if (config.url === '/auth/sso/refresh') {
          refreshCalls++
          await refreshGate
          if (mode === 'failure') return unauthorized(config)
          return response(config, { code: '200', data: mode === 'empty' ? {} : { accessToken: 'fresh' } })
        }
        if (mode === 'business401') return response(config, { code: '401001', message: 'Expired' })
        if (!config._retry && !config._signRetry) {
          initialCalls++
          if (initialCalls === 2) releaseRefresh()
          if (mode === 'late401' && initialCalls === 2) await retryGate
          return unauthorized(config)
        }
        retries++
        releaseLate401()
        if (mode === 'skew') return response(config, { code: '200', data: 'ok' })
        if (mode === 'retry401') return unauthorized(config)
        assert.equal(config.headers.get('Authorization'), 'Bearer fresh')
        return response(config, { code: '200', data: 'ok' })
      }
      return client
    }
  } })
  synthetic('vue', vue)
  synthetic('@/router', { default: router, resetRouter: () => { resets++ } })
  synthetic('notifications', { toast() {}, ElMessage: { error() {}, warning() {} } })
  synthetic('sign', {
    buildSignatureHeaders: async () => ({}), contentDigest: async () => '', paramDigest: async () => '',
    serializeRequestBody: data => ({ body: data }), stringifyParams: () => '',
    getAppSecret: () => '', syncServerTime: () => {
      if (mode === 'skew' && !skewSynced) {
        skewSynced = true
        return true
      }
      return false
    }, decryptData: async value => value
  })
  synthetic('api', {
    login: async () => ({}), logout: async () => ({}), register: async () => ({}),
    getUserMenus: async () => ({ data: [] }), getMyPermissions: async () => ({ data: [] })
  })
  if (app === 'admin') {
    const pinia = require('pinia')
    pinia.setActivePinia(pinia.createPinia())
    synthetic('pinia', pinia)
  }
  const files = app === 'mall'
    ? ['api/request.js', 'store/auth.js', 'store/session.js']
    : ['utils/request.ts', 'stores/user.ts']
  for (const file of files) {
    let source = readFileSync(new URL(file, root), 'utf8')
    if (file.endsWith('.ts')) {
      source = ts.transpileModule(source, {
        compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext }
      }).outputText
    }
    modules.set(file, new SourceTextModule(source, { context, identifier: file }))
  }
  const requestFile = files[0]
  const stateFile = files[1]
  const entry = new SourceTextModule(
    'export { default as request } from "' + requestFile + '"; export * from "' + stateFile + '"',
    { context }
  )
  await entry.link(specifier => {
    const id = {
      '@/utils/request': requestFile, '@/api/request': requestFile,
      '@/store/session': 'store/session.js', './session': 'store/session.js',
      '@/stores/user': stateFile, '@/api/mall': 'api', '@/api/auth': 'api',
      './sign': 'sign', './decrypt': 'sign', '@/utils/toast': 'notifications', 'element-plus': 'notifications'
    }[specifier] || specifier
    assert.ok(modules.has(id), 'Unexpected import: ' + specifier)
    return modules.get(id)
  })
  await entry.evaluate()
  const state = app === 'mall' ? entry.namespace.auth : entry.namespace.useUserStore()
  if (app === 'admin') {
    state.menus = [{ id: '1' }]
    state.roles = ['admin']
    state.permissions = ['order:view']
  }
  const request = entry.namespace.request
  return {
    state, storage, navigations,
    counters: () => ({ refreshCalls, retries, resets }),
    run: () => app === 'mall' ? request.get('/protected') : request({ url: '/protected', method: 'GET' })
  }
}

async function concurrentRequests(h) {
  let timer
  try {
    return await Promise.race([
      Promise.allSettled([h.run(), h.run()]),
      new Promise((_, reject) => { timer = setTimeout(() => reject(new Error('Requests remained pending')), 1000) })
    ])
  } finally {
    clearTimeout(timer)
  }
}

for (const app of ['mall', 'admin']) {
  for (const mode of ['failure', 'empty', 'retry401', 'business401']) {
    test(app + ': ' + mode + ' rejects every request and clears reactive identity', async () => {
      const h = await harness(app, mode)
      const results = await concurrentRequests(h)
      assert.deepEqual(results.map(result => result.status), ['rejected', 'rejected'])
      assert.equal(h.counters().refreshCalls, mode === 'business401' ? 0 : 1)
      assert.equal(h.storage.get('accessToken'), undefined)
      assert.equal(h.state.token, '')
      assert.ok(h.navigations.length > 0)
      if (app === 'mall') {
        assert.equal(h.state.isLogin(), false)
        assert.equal(h.state.username, '')
        assert.equal(h.state.userId, '')
        assert.equal(h.storage.get('mallUser'), undefined)
      } else {
        assert.equal(h.state.userInfo, null)
        assert.equal(h.state.menus.length, 0)
        assert.equal(h.state.roles.length, 0)
        assert.equal(h.state.permissions.length, 0)
        assert.equal(h.storage.get('userInfo'), undefined)
        assert.ok(h.counters().resets > 0)
      }
    })
  }
  test(app + ': concurrent 401 refreshes once and synchronizes the in-memory token', async () => {
    const h = await harness(app, 'success')
    const results = await concurrentRequests(h)
    assert.deepEqual(results.map(result => result.status), ['fulfilled', 'fulfilled'])
    assert.equal(h.counters().refreshCalls, 1)
    assert.equal(h.counters().retries, 2)
    assert.equal(h.state.token, 'fresh')
    assert.equal(h.storage.get('accessToken'), 'fresh')
    assert.equal(h.navigations.length, 0)
  })
  test(app + ': a late 401 from the old token reuses the refreshed token', async () => {
    const h = await harness(app, 'late401')
    const results = await concurrentRequests(h)
    assert.deepEqual(results.map(result => result.status), ['fulfilled', 'fulfilled'])
    assert.equal(h.counters().refreshCalls, 1)
    assert.equal(h.counters().retries, 2)
  })
  test(app + ': a clock-skew 401 re-signs and retries once without refreshing token', async () => {
    const h = await harness(app, 'skew')
    const result = await h.run()
    if (app === 'mall') {
      assert.equal(result, 'ok')
    } else {
      assert.deepEqual(result, { code: '200', data: 'ok' })
    }
    assert.equal(h.counters().refreshCalls, 0)
    assert.equal(h.counters().retries, 1)
    assert.equal(h.navigations.length, 0)
  })
}
