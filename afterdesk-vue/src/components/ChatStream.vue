<template>
  <div ref="scroller" class="stream">
    <template v-for="(it, i) in groups" :key="it.key || i">
      <!-- 案卷记录：说话人边栏 + 正文，不再使用左右气泡 -->
      <div v-if="it.kind === 'msg'" class="turn" :class="it.role.toLowerCase()">
        <span class="turn-who">{{ who(it.role) }}</span>
        <div class="turn-body">
          <div v-if="it.role === 'AI'" class="md" v-html="render(it.content)" />
          <div v-else class="plain">{{ it.content }}</div>
          <span v-if="it.streaming" class="caret" />
          <div v-if="it.citations?.length" class="cites">
            <div class="cites-title">引用来源</div>
            <div v-for="c in it.citations" :key="c.index" class="cite">
              <span class="idx">【{{ c.index }}】</span>
              <span class="doc">{{ c.docTitle }}</span>
              <span class="path">{{ c.titlePath }}</span>
              <span class="score">{{ c.score }}</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 机器记录：同一轮连续的 tool 合并成一块石墨，避免满屏小色块 -->
      <div v-else-if="it.kind === 'tools'" class="turn">
        <span class="turn-who">机器</span>
        <div class="trace" aria-label="工具调用记录">
          <div v-for="t in it.items" :key="t.key || t.tool" class="trace-row" :class="t.status">
            <span class="tool">{{ t.tool }}</span>
            <span class="note">{{ t.status === 'running' ? t.hint : (t.summary || '完成') }}</span>
            <span class="cost">{{ t.costMs ? t.costMs + 'ms' : '' }}</span>
          </div>
        </div>
      </div>

      <!-- 审批票据：需要人确认的退款动作 -->
      <div v-else-if="it.kind === 'approval'" class="turn">
        <span class="turn-who">待确认</span>
        <div class="approval" :class="it.status.toLowerCase()">
          <div class="ap-head">
            <span class="ap-title">需要你确认</span>
            <span class="machine muted">{{ it.approvalNo }}</span>
          </div>
          <div class="ap-body">
            <div class="ap-line"><b>{{ typeLabel(it.args?.type) }}</b>{{ it.args?.productName }}</div>
            <div class="ap-line sub">订单 {{ it.args?.orderNo }}，预计退款 <b>¥{{ it.args?.amount }}</b></div>
            <div class="ap-line sub">原因：{{ it.args?.reason }}</div>
          </div>
          <div v-if="it.status === 'PENDING'" class="ap-actions">
            <el-button size="small" type="primary" @click="$emit('approve', it)">确认提交</el-button>
            <el-button size="small" @click="$emit('reject', it)">取消</el-button>
          </div>
          <div v-else class="ap-actions">
            <span class="ap-state" :class="it.status.toLowerCase()">{{ approvalLabel(it.status) }}</span>
          </div>
        </div>
      </div>

      <div v-else-if="it.kind === 'sys'" class="sys">{{ it.content }}</div>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'

const props = defineProps({ items: { type: Array, default: () => [] } })
defineEmits(['approve', 'reject'])

const scroller = ref(null)

/** 把连续的 tool 项合并成一块“机器记录”，渲染成一个石墨块 */
const groups = computed(() => {
  const out = []
  for (const it of props.items) {
    if (it.kind === 'tool') {
      const last = out[out.length - 1]
      if (last && last.kind === 'tools') {
        last.items.push(it)
      } else {
        out.push({ kind: 'tools', items: [it], key: 'tools-' + (it.key || out.length) })
      }
    } else {
      out.push(it)
    }
  }
  return out
})

/** 说话人标签：顾客、AI、坐席、系统 */
function who(role) {
  return ({ USER: '顾客', AI: 'AI', AGENT: '坐席', SYSTEM: '系统' })[role] || role
}

marked.setOptions({ breaks: true, gfm: true })

/** Markdown 渲染必须消毒，避免模型输出带脚本的 HTML */
function render(md) {
  return DOMPurify.sanitize(marked.parse(md || ''))
}

function typeLabel(t) {
  return { REFUND: '退款', RETURN: '退货', EXCHANGE: '换货' }[t] || '售后'
}

function approvalLabel(status) {
  return { APPROVED: '已创建工单', REJECTED: '已取消', EXPIRED: '已过期' }[status] || status
}

onMounted(async () => {
  await nextTick()
  if (scroller.value) scroller.value.scrollTop = scroller.value.scrollHeight
})

watch(
  () => [props.items.length, props.items.at(-1)?.content?.length],
  async () => {
    await nextTick()
    if (scroller.value) scroller.value.scrollTop = scroller.value.scrollHeight
  }
)
</script>

<style scoped>
.stream {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 20px 28px 16px;
  display: flex;
  flex-direction: column;
}

.turn {
  display: grid;
  grid-template-columns: 56px minmax(0, 1fr);
  gap: 16px;
  padding: 14px 0;
  border-bottom: 1px solid var(--color-rule);
}

.turn-who {
  padding-top: 2px;
  color: var(--color-muted);
  font-size: 12px;
  line-height: 1.5;
}

.turn-body {
  min-width: 0;
  max-width: 70ch;
  color: var(--color-ink);
  font-size: 15px;
  line-height: 1.65;
}

.plain { white-space: pre-wrap; }

.caret {
  display: inline-block;
  width: 6px;
  height: 15px;
  margin-left: 2px;
  vertical-align: -3px;
  background: var(--color-accent);
  animation: blink 1s steps(2) infinite;
}

@keyframes blink { 50% { opacity: 0; } }

@media (prefers-reduced-motion: reduce) {
  .caret { animation: none; opacity: 1; }
}

.md :deep(p) { margin: 0 0 8px; }
.md :deep(p:last-child) { margin-bottom: 0; }
.md :deep(ul), .md :deep(ol) { margin: 6px 0; padding-left: 20px; }
.md :deep(code) {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--color-paper-2);
  font-family: var(--font-outlier);
  font-size: 12px;
}
.md :deep(strong) { font-weight: 600; }

.trace {
  display: grid;
  gap: 6px;
  padding: 12px 14px;
  border-radius: var(--radius-card);
  background: var(--color-graphite);
  color: var(--color-graphite-ink);
  font-family: var(--font-outlier);
  font-size: 12px;
  line-height: 1.5;
}

.trace-row {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(0, 1.6fr) auto;
  gap: 12px;
}

.tool { color: var(--color-accent-2); overflow-wrap: break-word; }
.note { color: var(--color-graphite-muted); }
.cost { color: var(--color-graphite-muted); text-align: right; }
.trace-row.running .note { color: var(--color-graphite-ink); }

.cites {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--color-rule);
  display: grid;
  gap: 6px;
}

.cites-title { font-size: 12px; color: var(--color-muted); }

.cite {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto auto;
  gap: 8px;
  align-items: baseline;
  color: var(--color-ink-2);
  font-size: 12px;
}

.cite .idx { color: var(--color-accent-deep); font-weight: 600; }
.cite .doc { font-weight: 500; }
.cite .path {
  overflow: hidden;
  color: var(--color-muted);
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cite .score { color: var(--color-muted); font-family: var(--font-outlier); }

.approval {
  max-width: 520px;
  padding: 14px 16px;
  border: 1px solid var(--color-rule-2);
  border-radius: var(--radius-card);
  background: var(--color-paper);
}

@supports (corner-shape: bevel) {
  .approval {
    border-radius: var(--cut-l) var(--radius-input);
    corner-shape: bevel round;
  }
}

.approval.approved { border-color: var(--color-success); }
.approval.rejected, .approval.expired { opacity: 0.65; }

.ap-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--color-rule);
}

.ap-title { color: var(--color-accent-deep); font-size: 12px; font-weight: 600; }

.ap-body { display: grid; gap: 6px; padding-top: 10px; }
.ap-line { font-size: 13px; line-height: 1.6; }
.ap-line b { font-weight: 600; }
.ap-line.sub { color: var(--color-ink-2); }

.ap-actions { display: flex; align-items: center; gap: 8px; margin-top: 12px; }

.ap-state { font-size: 12px; font-weight: 500; color: var(--color-muted); }
.ap-state.approved { color: var(--color-success); }

.sys {
  align-self: center;
  margin: 12px 0;
  color: var(--color-muted);
  font-size: 12px;
  text-align: center;
}
</style>
