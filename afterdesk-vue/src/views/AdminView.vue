<template>
  <div class="admin">
    <header class="head">
      <div class="tabs">
        <button :class="{ on: tab === 'kb' }" @click="tab = 'kb'">知识库</button>
        <button :class="{ on: tab === 'product' }" @click="tab = 'product'">商品管理</button>
        <button :class="{ on: tab === 'user' }" @click="tab = 'user'">用户管理</button>
        <button :class="{ on: tab === 'ticket' }" @click="tab = 'ticket'">售后工单</button>
        <button :class="{ on: tab === 'order' }" @click="tab = 'order'">商城订单</button>
        <button :class="{ on: tab === 'lcq' }" @click="tab = 'lcq'">低置信池</button>
      </div>
    </header>

    <KbPanel v-if="tab === 'kb'" />
    <ProductPanel v-else-if="tab === 'product'" />
    <UserPanel v-else-if="tab === 'user'" />
    <TicketPanel v-else-if="tab === 'ticket'" />
    <OrderPanel v-else-if="tab === 'order'" />
    <LowConfidencePanel v-else-if="tab === 'lcq'" />
  </div>
</template>

<script setup>
import { ref } from 'vue'
import KbPanel from './admin/KbPanel.vue'
import ProductPanel from './admin/ProductPanel.vue'
import UserPanel from './admin/UserPanel.vue'
import TicketPanel from './admin/TicketPanel.vue'
import OrderPanel from './admin/OrderPanel.vue'
import LowConfidencePanel from './admin/LowConfidencePanel.vue'
import '../styles/admin.css'

const tab = ref('kb')
</script>

<style scoped>
.admin { height: 100%; display: flex; flex-direction: column; background: var(--color-paper-2); }
.head { padding: 0 24px; background: var(--color-paper); border-bottom: 1px solid var(--color-rule); }
.tabs { display: flex; gap: 0; }
.tabs button {
  border: none; border-bottom: 2px solid transparent; background: transparent;
  padding: 14px 14px 12px; cursor: pointer;
  font-size: 13px; color: var(--color-muted);
}
.tabs button:hover { color: var(--color-ink); }
.tabs button.on { color: var(--color-accent-deep); border-bottom-color: var(--color-accent); font-weight: 600; }
</style>
