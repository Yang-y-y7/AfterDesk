import js from '@eslint/js'
import pluginVue from 'eslint-plugin-vue'
import globals from 'globals'

/**
 * ESLint 9 flat config：Vue 3 + <script setup>。
 * 只启用 essential 规则集，不引入排版类规则，避免对存量页面做大规模格式改造。
 */
export default [
  {
    ignores: ['dist/**', 'node_modules/**']
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/essential'],
  {
    files: ['**/*.{js,mjs,cjs,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.node,
        // <script setup> 的编译宏由 Vue 编译器注入，不是运行时全局
        defineProps: 'readonly',
        defineEmits: 'readonly',
        defineExpose: 'readonly',
        withDefaults: 'readonly'
      }
    },
    rules: {
      // 存量代码里有大量只写注释的 catch，保留可读性，不强制补语句
      'no-empty': ['error', { allowEmptyCatch: true }],
      // 允许下划线开头的占位参数
      'no-unused-vars': ['warn', { argsIgnorePattern: '^_', varsIgnorePattern: '^_' }],
      'no-console': 'off',
      // 页面组件名不是单词组件（Login/Register 等），关闭该命名限制
      'vue/multi-word-component-names': 'off',
      // ChatStream 的 v-html 内容已经过 DOMPurify 消毒
      'vue/no-v-html': 'off'
    }
  }
]
