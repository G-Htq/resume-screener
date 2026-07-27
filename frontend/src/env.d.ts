/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<{}, {}, any>
  export default component
}

// element-plus 的 locale 以 .mjs 形式按需引入，无独立类型声明
declare module 'element-plus/dist/locale/*.mjs' {
  const locale: any
  export default locale
}