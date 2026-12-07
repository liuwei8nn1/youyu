import { reactive } from 'vue'

function readUser() {
  try {
    return JSON.parse(localStorage.getItem('mallUser') || 'null')
  } catch {
    return null
  }
}

export const getAccessToken = () => localStorage.getItem('accessToken')

const saved = readUser()
export const session = reactive({
  token: getAccessToken() || '',
  userId: saved?.userId || '',
  username: saved?.username || '',
  userType: saved?.userType ?? null
})

export function saveTokens(accessToken) {
  localStorage.setItem('accessToken', accessToken)
  session.token = accessToken
}

export function clearTokens() {
  localStorage.removeItem('accessToken')
  localStorage.removeItem('mallUser')
  Object.assign(session, { token: '', userId: '', username: '', userType: null })
}
