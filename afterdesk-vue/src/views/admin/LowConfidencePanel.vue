<template>
  <div class="panel-body">
    <div class="toolbar">
      <el-radio-group v-model="statusFilter" size="small" @change="reload">
        <el-radio-button label="">全部</el-radio-button>
        <el-radio-button label="PENDING">待审核</el-radio-button>
        <el-radio-button label="APPROVED">已补录</el-radio-button>
        <el-radio-button label="REJECTED">已拒绝</el-radio-button>
      </el-radio-group>
      <el-button size="small" @click="load()">刷新</el-button>
      <span class="muted small">
        知识库答不上来的问题会落到这里；审核通过后自动生成知识文档并进入解析队列
      </span>
    </div>

    <el-empty v-if="!rows.length" description="低置信池是空的——AI 每次答不上来的问题都会自动落进来" />
    <el-table v-else v-loading="loading" :data="rows" size="small" class="table">
      <el-table-column prop="id" label="#" width="56" />
      <el-table-column prop="question" label="用户问题" min-width="260" show-overflow-tooltip />
      <el-table-column label="信号" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="row.signalKind === 'NO_HIT' ? 'danger' : 'warning'" effect="plain">
            {{ row.signalKind === 'NO_HIT' ? '无召回' : '低于阈值' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="最高分" width="90">
        <template #default="{ row }">
          <span class="mono">{{ row.topScore == null ? '-' : Number(row.topScore).toFixed(3) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="次数" width="70">
        <template #default="{ row }">
          <span class="mono">{{ row.seenCount }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="96">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="最近出现" width="150">
        <template #default="{ row }">
          <span class="mono muted">{{ (row.lastSeenAt || '').replace('T', ' ').slice(0, 19) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <template v-if="row.status === 'PENDING'">
            <el-button size="small" type="primary" :loading="busyId === row.id" @click="approve(row)">
              通过并补录
            </el-button>
            <el-button size="small" @click="reject(row)">拒绝</el-button>
          </template>
          <span v-else-if="row.docId" class="mono muted small">文档 #{{ row.docId }}</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination v-if="total > size" class="pager" layout="prev, pager, next" :total="total"
                   :page-size="size" :current-page="page" @current-change="(p) => { page = p; load() }" />
  </div>
</template>

<script setup>
/**
 * 低置信池审核面板（ticket #14）：AI 答不上来的问题自动落池，
 * 管理员「通过并补录」后生成知识文档走摄取管道，下次同类问题即可命中。
 */
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { lcqApi } from '../../api'
import { usePagedList } from '../../composables/usePagedList'

const statusFilter = ref('')
const busyId = ref(null)
const { rows, page, total, loading, size, load } = usePagedList(
  ({ page: p, size: s }) => lcqApi.list({ status: statusFilter.value || undefined, page: p, size: s }).then(r => r.data)
)

/** 状态筛选变化后从头拉取 */
function reload() {
  load(true)
}

/** 通过并补录：生成知识文档走摄取管道，成功后提示文档号 */
async function approve(row) {
  busyId.value = row.id
  try {
    const res = await lcqApi.approve(row.id)
    ElMessage.success('已补录知识库，文档 #' + (res.data?.docId ?? '-'))
    load()
  } finally {
    busyId.value = null
  }
}

/** 拒绝：问题不入知识库 */
async function reject(row) {
  busyId.value = row.id
  try {
    await lcqApi.reject(row.id)
    ElMessage.info('已拒绝该问题')
    load()
  } finally {
    busyId.value = null
  }
}

function statusTag(s) {
  return s === 'PENDING' ? 'warning' : s === 'APPROVED' ? 'success' : 'info'
}

function statusLabel(s) {
  return s === 'PENDING' ? '待审核' : s === 'APPROVED' ? '已补录' : '已拒绝'
}

load()
</script>

<style scoped>
.pager { margin-top: 12px; justify-content: flex-end; display: flex; }
</style>
