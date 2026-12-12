<template>
  <div class="desk">
    <aside class="side" :class="{ 'is-open': leftOpen }" id="desk-sessions" aria-label="会话列表">
      <div class="tabs">
        <button :class="{ on: tab === 'waiting' }" @click="tab = 'waiting'">排队 {{ waiting.length }}</button>
        <button :class="{ on: tab === 'mine' }" @click="tab = 'mine'">接待 {{ mine.length }}</button>
        <button class="drawer-close" type="button" @click="leftOpen = false">关闭</button>
      </div>
      <div class="list">
        <div v-for="s in currentList" :key="s.id" class="item" :class="{ on: s.id === currentId }" @click="open(s)">
          <div class="row1"><span class="mono">{{ s.sessionNo }}</span>
            <el-tag size="small" :type="s.priority >= 80 ? 'danger' : s.priority >= 50 ? 'warning' : 'info'">
              {{ s.transferReason || '等待' }}
            </el-tag>
          </div>
          <div class="row2">{{ s.lastMessage || '暂无消息' }}</div>
        </div>
        <el-empty v-if="!currentList.length" description="暂无会话" :image-size="50" />
      </div>
      <div class="foot">{{ online ? '在线接待中' : '离线' }}</div>
    </aside>

    <section class="main">
      <header class="head">
        <div class="head-left">
          <button class="drawer-btn" type="button" data-drawer="side" :aria-expanded="leftOpen" aria-controls="desk-sessions" @click="openDrawer('left')">会话</button>
          <div>{{ current?.sessionNo || '选择一个会话' }}</div>
        </div>
        <div class="head-actions">
          <button class="drawer-btn" type="button" data-drawer="ctx" :aria-expanded="rightOpen" aria-controls="desk-context" @click="openDrawer('right')">上下文</button>
          <el-button v-if="current && current.status === 'WAITING'" type="primary" size="small" @click="accept">接管</el-button>
          <el-button v-if="current" size="small" @click="closeSession">结束会话</el-button>
        </div>
      </header>
      <ChatStream :items="items" />
      <footer class="composer" v-if="current">
        <el-input v-model="reply" type="textarea" :rows="2" resize="none" placeholder="以客服身份回复…" @keydown.enter.exact.prevent="sendReply" />
        <div class="composer-foot"><span class="hint muted">Enter 发送</span><el-button type="primary" @click="sendReply">回复</el-button></div>
      </footer>
    </section>

    <aside class="ctx" :class="{ 'is-open': rightOpen }" id="desk-context" aria-label="顾客上下文">
      <button class="drawer-close ctx-close" type="button" @click="rightOpen = false">关闭</button>
      <div class="block">
        <h4>交接摘要</h4>
        <p class="summary">{{ summary || '接管会话后自动生成' }}</p>
      </div>
      <div class="block">
        <h4>提示</h4>
        <ul class="muted small">
          <li>接管时会自动生成摘要，不用从零读聊天记录</li>
          <li>AI 在你服务期间不会再插话</li>
          <li>工单处理去「管理 → 工单」</li>
        </ul>
      </div>
    </aside>

    <div class="drawer-mask" :class="{ 'is-open': leftOpen || rightOpen }" @click="closeDrawers" />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { workbenchApi, ensureFreshToken } from '../api'
import { ChatSocket } from '../utils/ws'
import ChatStream from '../components/ChatStream.vue'

const tab = ref('waiting')
const waiting = ref([])
const mine = ref([])
const current = ref(null)
const currentId = ref(null)
const items = ref([])
const summary = ref('')
const reply = ref('')
const online = ref(false)
const leftOpen = ref(false)
const rightOpen = ref(false)
let socket = null
let timer = null

const currentList = computed(() => (tab.value === 'waiting' ? waiting.value : mine.value))

async function refresh() {
  const [w, m] = await Promise.all([workbenchApi.waiting(), workbenchApi.mine()])
  waiting.value = w
  mine.value = m
}

async function open(s) {
  current.value = s
  currentId.value = s.id
  leftOpen.value = false
  rightOpen.value = false
  const list = await workbenchApi.messages(s.id)
  items.value = list.map((m) => ({
    kind: m.role === 'SYSTEM' ? 'sys' : 'msg',
    role: m.role,
    content: m.content,
  }))
  summary.value = ''
  try {
    const r = await workbenchApi.summary(s.id)
    if (r?.raw) summary.value = JSON.parse(r.raw).summary || ''
  } catch {
    // 没摘要就不显示
  }
}

async function accept() {
  summary.value = '正在生成交接摘要…'
  let r
  try {
    r = await workbenchApi.accept(currentId.value)
  } catch (e) {
    summary.value = ''
    ElMessage.warning(e?.response?.data?.message || '这个会话已经被取消或接管了')
    await refresh()
    return
  }
  current.value = { ...current.value, status: 'AGENT' }
  if (r.summary) summary.value = r.summary
  ElMessage.success('已接管')
  // 列表刷新放到后面，不挡接管反馈
  refresh()
}

async function closeSession() {
  await workbenchApi.close(currentId.value)
  ElMessage.success('会话已结束')
  current.value = null
  items.value = []
  await refresh()
}

async function sendReply() {
  if (!reply.value.trim()) return
  const content = reply.value.trim()
  await workbenchApi.reply(currentId.value, content)
  items.value.push({ kind: 'msg', role: 'AGENT', content })
  reply.value = ''
}

let refreshLock = false
async function safeRefresh() {
  if (refreshLock) return
  refreshLock = true
  try {
    await refresh()
  } finally {
    setTimeout(() => { refreshLock = false }, 300)
  }
}

/** 移动端抽屉互斥：同一时间只打开会话列表或顾客上下文 */
function openDrawer(which) {
  leftOpen.value = which === 'left'
  rightOpen.value = which === 'right'
}

function closeDrawers() {
  leftOpen.value = false
  rightOpen.value = false
}

function onDrawerKeydown(event) {
  if (event.key === 'Escape') closeDrawers()
}

function onFrame(f) {
  if (f.type === 'QUEUE_CHANGED') {
    safeRefresh()
  }
  if (f.type === 'AGENT_LEFT') {
    if (f.sessionId === currentId.value) {
      current.value = null
      currentId.value = null
      items.value = []
      summary.value = ''
      ElMessage.info('用户已结束人工服务')
    }
    safeRefresh()
  }
  if (f.type === 'SESSION_CLOSED') {
    // 用户主动结束 / 坐席结束：清掉当前会话，避免继续往已结束的会话里发消息
    if (f.sessionId === currentId.value || !f.sessionId) {
      current.value = null
      currentId.value = null
      items.value = []
      summary.value = ''
      ElMessage.info(f.by === 'user' ? '用户已结束本次会话' : '会话已结束')
    }
    safeRefresh()
  }
  if (f.type === 'SESSION_SUMMARY' && f.sessionId === currentId.value) {
    summary.value = f.summary || ''
  }
  if (f.type === 'AGENT_MESSAGE' && f.from === 'USER' && f.sessionId === currentId.value) {
    items.value.push({ kind: 'msg', role: 'USER', content: f.content })
  }
  if (f.type === 'READY') online.value = true
}

onMounted(async () => {
  await refresh()
  socket = new ChatSocket(ensureFreshToken, onFrame, (st) => {
    online.value = st === 'open'
    if (st === 'open') resyncAfterReconnect()
  })
  socket.connect()
  await workbenchApi.heartbeat()
  timer = setInterval(async () => {
    await workbenchApi.heartbeat()
    await refresh()
  }, 5000)
  window.addEventListener('keydown', onDrawerKeydown)
})

/** 断线重连后补拉数据：断线期间的排队变化、客服消息都会丢 */
let deskFirstOpen = true
async function resyncAfterReconnect() {
  if (deskFirstOpen) {
    deskFirstOpen = false
    return
  }
  await refresh()
  if (currentId.value) {
    const list = await workbenchApi.messages(currentId.value)
    items.value = list.map((m) => ({
      kind: m.role === 'SYSTEM' ? 'sys' : 'msg',
      role: m.role,
      content: m.content,
    }))
  }
}

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onDrawerKeydown)
  socket?.close()
  if (timer) clearInterval(timer)
})
</script>

<style scoped>
.desk {
  display: grid; grid-template-columns: 280px minmax(0, 1fr) 280px;
  height: 100%; min-height: 0; overflow: hidden; background: var(--color-paper-2);
}
.side { background: var(--color-paper); border-right: 1px solid var(--color-rule); display: flex; flex-direction: column; min-height: 0; }
.tabs { display: flex; gap: 0; padding: 0 12px; border-bottom: 1px solid var(--color-rule); }
.tabs button { flex: 1; border: none; border-bottom: 2px solid transparent; background: transparent; padding: 10px 4px; cursor: pointer; font-size: 12px; color: var(--color-muted); }
.tabs button.on { color: var(--color-accent-deep); border-bottom-color: var(--color-accent); font-weight: 600; }
.list { flex: 1; overflow-y: auto; padding: 0; display: grid; grid-template-columns: minmax(0, 1fr); gap: 0; align-content: start; }
.item { padding: 10px 12px; cursor: pointer; border-bottom: 1px solid var(--color-rule); min-width: 0; overflow: hidden; }
.item:hover { background: var(--color-paper-2); }
.item.on { background: var(--color-accent-wash); }
.row1 { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; font-size: 11px; min-width: 0; }
.row2 { font-size: 12px; color: var(--color-ink-2); margin-top: 4px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.foot { padding: 12px; font-size: 12px; color: var(--color-muted); border-top: 1px solid var(--color-rule); }
.main { display: flex; flex-direction: column; min-width: 0; min-height: 0; overflow: hidden; background: var(--color-paper); }
.head { height: 56px; display: flex; justify-content: space-between; align-items: center; padding: 0 20px; background: var(--color-paper); border-bottom: 1px solid var(--color-rule); font-weight: 600; }
.head-left { display: flex; align-items: center; gap: 8px; min-width: 0; }
.head-left > div { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.head-actions { display: flex; align-items: center; gap: 8px; }
.composer { padding: 12px 20px 16px; background: var(--color-paper); border-top: 1px solid var(--color-rule); }
.composer-foot { display: flex; justify-content: space-between; align-items: center; margin-top: 8px; }
.ctx { background: var(--color-paper); border-left: 1px solid var(--color-rule); padding: 16px; display: grid; gap: 20px; align-content: start; overflow-y: auto; min-height: 0; }
.block h4 { margin: 0 0 8px; font-size: 12px; color: var(--color-muted); font-weight: 500; }
.summary { font-size: 13px; line-height: 1.7; white-space: pre-wrap; color: var(--color-ink); }
.small { font-size: 12px; }
.ctx ul { margin: 0; padding-left: 16px; display: grid; gap: 6px; }

/* 移动端抽屉：72rem 收起上下文，60rem 收起会话列表 */
.drawer-btn,
.drawer-close,
.drawer-mask { display: none; }

.drawer-btn {
  align-items: center;
  justify-content: center;
  min-height: 28px;
  padding: 0 8px;
  border: 1px solid var(--color-rule-2);
  border-radius: var(--radius-input);
  background: var(--color-paper);
  color: var(--color-ink-2);
  font-size: 12px;
  cursor: pointer;
}

.drawer-btn:hover { color: var(--color-ink); background: var(--color-paper-2); }

.drawer-close {
  align-items: center;
  padding: 0 2px;
  border: 0;
  background: none;
  color: var(--color-muted);
  font-size: 12px;
  cursor: pointer;
}

.drawer-close:hover { color: var(--color-ink); }

.tabs .drawer-close { flex: 0 0 auto; border: 0; }

@media (max-width: 72rem) {
  .desk { grid-template-columns: 280px minmax(0, 1fr); }

  .ctx {
    position: fixed;
    top: 0;
    right: 0;
    bottom: 0;
    z-index: 40;
    width: min(340px, 86vw);
    padding-top: 52px;
    border-left: 1px solid var(--color-rule);
    box-shadow: var(--shadow);
    transform: translateX(100%);
    transition: transform 220ms cubic-bezier(0.16, 1, 0.3, 1);
  }

  .ctx.is-open { transform: translateX(0); }
  .ctx .ctx-close { display: inline-flex; position: absolute; top: 14px; right: 14px; }
  .drawer-btn[data-drawer="ctx"] { display: inline-flex; }

  .drawer-mask {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 39;
    background: color-mix(in oklab, var(--color-ink) 45%, transparent);
    opacity: 0;
    pointer-events: none;
    transition: opacity 180ms;
  }

  .drawer-mask.is-open { opacity: 1; pointer-events: auto; }
}

@media (max-width: 60rem) {
  .desk { grid-template-columns: minmax(0, 1fr); }

  .side {
    position: fixed;
    top: 0;
    left: 0;
    bottom: 0;
    z-index: 40;
    width: min(300px, 86vw);
    border-right: 1px solid var(--color-rule);
    box-shadow: var(--shadow);
    transform: translateX(-100%);
    transition: transform 220ms cubic-bezier(0.16, 1, 0.3, 1);
  }

  .side.is-open { transform: translateX(0); }
  .drawer-btn[data-drawer="side"] { display: inline-flex; }
  .side .drawer-close { display: inline-flex; }

  .head {
    height: auto;
    min-height: 56px;
    flex-wrap: wrap;
    gap: 8px;
    padding: 8px 12px;
  }

  .head-left { min-width: 0; flex: 1 1 auto; }
  .head-actions { flex: 0 0 auto; flex-wrap: wrap; }
}

@media (prefers-reduced-motion: reduce) {
  .side,
  .ctx,
  .drawer-mask { transition: none; }
}
</style>