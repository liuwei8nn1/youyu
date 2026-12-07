let toastEl = null
let hideTimer = null

/**
 * 轻量提示（无 UI 库，用固定定位的 DOM 节点）
 * @param {string} message 提示文案
 */
export function toast(message) {
  if (!message) return
  if (!toastEl) {
    toastEl = document.createElement('div')
    toastEl.className = 'yy-toast'
    document.body.appendChild(toastEl)
  }
  toastEl.textContent = message
  // 强制回流，保证连续提示时动画能重新播放
  void toastEl.offsetWidth
  toastEl.classList.add('show')

  clearTimeout(hideTimer)
  hideTimer = setTimeout(() => {
    toastEl.classList.remove('show')
  }, 2200)
}
