<template>
  <div class="shell">
    <header class="topbar">
      <div class="brand">
        <span class="name">AfterDesk</span>
        <span class="tag">售后 Agent</span>
      </div>
      <nav class="nav">
        <router-link to="/shop" class="nav-item" active-class="on">商城</router-link>
        <router-link to="/orders" class="nav-item" active-class="on">我的订单</router-link>
        <router-link to="/wallet" class="nav-item" active-class="on">我的钱包</router-link>
        <router-link to="/chat" class="nav-item" active-class="on">客服对话</router-link>
        <router-link v-if="auth.isStaff" to="/workbench" class="nav-item" active-class="on">工作台</router-link>
        <router-link v-if="auth.isAdmin" to="/admin" class="nav-item" active-class="on">管理</router-link>
      </nav>
      <div class="me">
        <span class="who">{{ auth.user?.nickname || auth.user?.username }}</span>
        <span class="role">{{ roleLabel }}</span>
        <el-button link size="small" @click="logout">退出</el-button>
      </div>
    </header>
    <main class="main"><router-view /></main>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()
const roleLabel = computed(() => ({ USER: '顾客', AGENT: '客服', ADMIN: '管理员' }[auth.role] || ''))
function logout() {
  auth.logout()
  router.push('/login')
}
</script>

<style scoped>
.shell { display: flex; flex-direction: column; height: 100%; }
.topbar {
  height: 64px; flex: 0 0 64px; display: flex; align-items: center; gap: 28px;
  padding: 0 24px; background: var(--color-paper); border-bottom: 1px solid var(--color-rule);
}
.brand { display: flex; align-items: baseline; gap: 10px; }
.name { font-family: var(--font-display); font-weight: 600; letter-spacing: -0.02em; font-size: 17px; }
.tag {
  padding-left: 10px; border-left: 1px solid var(--color-rule-2);
  font-size: 12px; color: var(--color-muted);
}
.nav { display: flex; gap: 2px; flex: 1; }
.nav-item {
  padding: 6px 10px; border-radius: 6px; color: var(--color-ink-2);
  text-decoration: none; font-size: 13px;
}
.nav-item:hover { color: var(--color-ink); background: var(--color-paper-2); }
.nav-item.on { background: var(--color-accent-wash); color: var(--color-accent-deep); font-weight: 600; }
.me { display: flex; align-items: center; gap: 10px; font-size: 13px; }
.who { font-weight: 500; }
.role { color: var(--color-muted); font-size: 12px; }
.main { flex: 1; min-height: 0; }

@media (max-width: 960px) {
  .topbar {
    height: auto;
    flex: 0 0 auto;
    flex-wrap: wrap;
    gap: 8px 16px;
    padding: 8px 16px;
  }
  .brand { flex: 1 1 auto; }
  .nav {
    order: 3;
    flex: 1 0 100%;
    flex-wrap: wrap;
    gap: 2px;
  }
  .me { flex: 0 0 auto; }
}
</style>