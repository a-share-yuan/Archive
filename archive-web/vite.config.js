import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath } from 'url'

/**
 * 原生二进制依赖兜底插件。
 *
 * <p>问题链路（两个来源）：
 * 1) @open-file-viewer/core 的 office 插件链会动态 import('emf-converter')，
 *    emf-converter 内部再动态 import('@napi-rs/canvas')；
 * 2) pdfjs-dist@4.x 的 optionalDependencies 也声明了 @napi-rs/canvas。
 *    于是 npm 会把 @napi-rs/canvas 装进 node_modules，而 @napi-rs/canvas/js-binding.js
 *    里是 `require('@napi-rs/canvas-win32-x64-msvc')` —— 该平台包的 package.json
 *    main 直接指向 skia.win32-x64-msvc.node（一个二进制文件）。
 *    Rollup 按 JS 解析 .node 必然报
 *    「Unexpected character '\0' (Note that you need plugins to import files that are not JavaScript)」。
 *
 * <p>解决：把整包 @napi-rs/canvas 在解析期顶成一个空模块。
 * 浏览器端根本用不到它——emf-converter 的 ensureNodeCanvasModule() 在
 * 「存在 document 或 OffscreenCanvas」时直接返回 null，走不到 native 分支；
 * 该能力只在 Node 侧（服务端 EMF 位图转换）有意义。
 *
 * <p>注意：不能只拦 ".node" 后缀。require('@napi-rs/canvas-win32-x64-msvc')
 * 的 source 是<b>包名</b>，要到解析出 .node 文件路径才看得到后缀，拦不住；
 * 必须按包名前缀拦。</p>
 *
 * <p>注：package.json 已把 @open-file-viewer/* 锁在 0.1.42（与 fssc-web 一致），
 * 该版本的 emf-converter 是 2.x，本身不引原生模块；本插件是防依赖树漂移的兜底。</p>
 */
const NATIVE_PKG_PREFIXES = ['@napi-rs/canvas']

function nativeModuleStub() {
  return {
    name: 'archive-native-module-stub',
    enforce: 'pre',
    resolveId(source) {
      // 直接以 .node 结尾的 import（罕见）也一并兜住
      if (source.endsWith('.node')) return '\0archive-native-empty'
      // 包名形式：@napi-rs/canvas 及其平台子包 @napi-rs/canvas-win32-x64-msvc
      if (NATIVE_PKG_PREFIXES.some((p) => source === p || source.startsWith(p + '/'))) {
        return '\0archive-native-empty'
      }
      return null
    },
    load(id) {
      if (id === '\0archive-native-empty') {
        // 保持 default 导出形状，兼容 emf-converter 的 `await import(...)` 用法
        return 'export default {}; export const createCanvas = () => null;'
      }
      return null
    },
  }
}

/**
 * /api 代理到独立后端 accounting-archive-server（端口 8096）。
 * 后端未启动时，vite 默认只在终端刷 ECONNREFUSED，浏览器侧得到的是无响应体错误，
 * 页面表现为"白屏 + 一堆失败请求"。这里兜底返回 503 JSON，
 * 前端响应拦截器即可识别为"后端未连接"并弹出顶部横幅给出明确指引。
 */
const backendProxy = {
  // 后端端口可用 ARCHIVE_API_TARGET 覆盖（例如：set ARCHIVE_API_TARGET=http://127.0.0.1:18096）
  target: process.env.ARCHIVE_API_TARGET || 'http://127.0.0.1:8096',
  changeOrigin: true,
  configure: (proxy) => {
    proxy.on('error', (err, _req, res) => {
      const code = err?.code
      const down = code === 'ECONNREFUSED' || code === 'ETIMEDOUT' || code === 'EHOSTUNREACH'
      try {
        if (res && !res.headersSent) {
          res.writeHead(down ? 503 : 502, { 'Content-Type': 'application/json;charset=utf-8' })
          res.end(JSON.stringify({
            code: down ? 503 : 502,
            success: false,
            data: null,
            msg: down
              ? '后端服务未启动：请先运行 accounting-archive-server（端口 8096）'
              : '代理转发失败：' + (err?.message || '未知错误'),
          }))
        } else if (res) {
          res.end()
        }
      } catch { /* 连接已断开，忽略 */ }
    })
  },
}

export default defineConfig({
  plugins: [vue(), nativeModuleStub()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  // dev 模式的依赖预打包由 esbuild 完成，不走 Rollup 插件链，
  // 因此 nativeModuleStub() 拦不住 @napi-rs/canvas 链路的 .node 文件。
  // 这里显式给 .node 声明 esbuild 的 empty loader（空模块），
  // 让预打包阶段把二进制文件当作空文件处理，与生产构建行为保持一致。
  optimizeDeps: {
    esbuildOptions: {
      loader: { '.node': 'empty' },
    },
  },
  server: {
    // 独立档案前端独立占用端口，避免与会计系统前端（8080）冲突
    port: 8097,
    proxy: { '/api': backendProxy },
  },
  preview: {
    port: 8097,
    proxy: { '/api': backendProxy },
  },
  build: {
    outDir: 'dist',
    emptyOutDir: false,
    chunkSizeWarningLimit: 1500,
    rollupOptions: {
      output: {
        // 手工分包：element-plus 与文件预览相关依赖各自独立 chunk，避免打进业务页面
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          if (id.includes('element-plus') || id.includes('@element-plus')) return 'element'
          if (id.includes('@open-file-viewer') || id.includes('pdfjs-dist')) return 'viewer'
        },
      },
    },
  },
})
