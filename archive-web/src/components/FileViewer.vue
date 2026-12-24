<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <el-dialog
    v-model="visible"
    fullscreen
    :show-close="false"
    append-to-body
    destroy-on-close
    class="fv-dialog"
    @closed="releaseThumbnails"
  >
    <div class="fv-workspace">
      <header class="fv-topbar">
        <div class="fv-brand" aria-hidden="true">
          <span class="fv-brand__sheet"></span>
          <el-icon><Document /></el-icon>
        </div>
        <div class="fv-heading">
          <span class="fv-eyebrow">统一文件预览</span>
          <h2>{{ title }}</h2>
        </div>
        <div class="fv-topbar__actions">
          <el-tag type="info" effect="plain" class="fv-readonly"><el-icon><Lock /></el-icon>只读</el-tag>
          <el-button class="fv-info-toggle" text @click="infoVisible = !infoVisible">
            <el-icon><InfoFilled /></el-icon>文件信息
          </el-button>
          <el-button circle aria-label="关闭文件预览" @click="visible = false">
            <el-icon><Close /></el-icon>
          </el-button>
        </div>
      </header>

      <aside class="fv-files" aria-label="文件缩略图列表">
        <div class="fv-files__head">
          <strong>文件目录</strong>
          <span>{{ files.length }} 件</span>
        </div>
        <div class="fv-files__scroll">
          <button
            v-for="(item, index) in files"
            :key="`${String(item.id)}-${index}`"
            type="button"
            :class="['fv-file', { 'is-active': index === activeIndex, 'is-error': item.status === 'error' }]"
            :aria-current="index === activeIndex ? 'true' : undefined"
            @click="activeIndex = index"
          >
            <span class="fv-thumb">
              <img v-if="item.thumb" :src="item.thumb" alt="" />
              <span v-else class="fv-thumb__paper" :class="`is-${fileKind(item).toLowerCase()}`">
                <span class="fv-thumb__fold"></span>
                <el-icon><Document v-if="fileKind(item) !== 'IMAGE'" /><Picture v-else /></el-icon>
                <b>{{ fileExtension(item) || fileKind(item) }}</b>
                <i></i><i></i><i class="is-short"></i>
              </span>
              <span v-if="item.status === 'loading'" class="fv-thumb__loading"><el-icon class="is-loading"><Loading /></el-icon></span>
            </span>
            <span class="fv-file__text">
              <span class="fv-file__name">{{ item.name }}</span>
              <span class="fv-file__meta">{{ itemIndexLabel(index) }} · {{ item.status === 'error' ? '加载失败' : fileKind(item) }}</span>
            </span>
            <el-icon v-if="index === activeIndex" class="fv-file__marker"><ArrowRight /></el-icon>
          </button>
          <div v-if="!files.length" class="fv-files__empty">暂无可预览文件</div>
        </div>
      </aside>

      <main class="fv-main">
        <div class="fv-document-head">
          <div>
            <span class="fv-document-head__index">{{ itemIndexLabel(activeIndex) }}</span>
            <strong>{{ current?.name || '正在准备文档' }}</strong>
          </div>
          <div class="fv-document-nav">
            <el-button text :disabled="activeIndex <= 0" @click="previous">
              <el-icon><Back /></el-icon><span>上一件</span>
            </el-button>
            <el-button text :disabled="activeIndex >= files.length - 1" @click="next">
              <span>下一件</span><el-icon><Right /></el-icon>
            </el-button>
          </div>
        </div>

        <div class="fv-stage">
          <div v-if="!current" class="fv-state">
            <span class="fv-state__paper"><el-icon><Document /></el-icon></span>
            <strong>正在准备预览工作区</strong>
            <span>文件内容加载完成后将在此显示</span>
          </div>
          <div v-else-if="current.status === 'loading'" class="fv-state" role="status">
            <span class="fv-loader"><i></i><i></i><i></i></span>
            <strong>正在加载 {{ current.name }}</strong>
            <span>已隔离当前文件的取流过程，可继续查看其他文件</span>
          </div>
          <div v-else-if="current.status === 'error'" class="fv-state fv-state--error" role="alert">
            <span class="fv-state__paper"><el-icon><WarningFilled /></el-icon></span>
            <strong>当前文件暂时无法预览</strong>
            <p>{{ current.error }}</p>
            <el-button type="primary" plain :loading="retrying" @click="retryCurrent">重新加载</el-button>
            <span>其他文件不受影响</span>
          </div>
          <OpenFileViewer
            v-else
            :key="`${String(current.id)}-${activeIndex}-${current.file?.lastModified || 0}`"
            :file="current.file"
            :file-name="current.name"
            :plugins="plugins"
            width="100%"
            height="100%"
            fit="contain"
            :theme="viewerTheme"
            @load="markReady(current)"
            @error="markError(current, $event)"
          />
        </div>
        <footer class="fv-stagebar">
          <span><el-icon><View /></el-icon>可在预览工具栏中缩放、旋转或翻页</span>
          <span><el-icon><Lock /></el-icon>预览不会修改原始文件</span>
        </footer>
      </main>

      <aside :class="['fv-inspector', { 'is-open': infoVisible }]" aria-label="文件元数据">
        <div class="fv-inspector__head">
          <div><span class="fv-eyebrow">DOCUMENT DETAILS</span><h3>文件信息</h3></div>
          <el-button class="fv-inspector__close" circle aria-label="关闭文件信息" @click="infoVisible = false"><el-icon><Close /></el-icon></el-button>
        </div>
        <div class="fv-inspector__body">
          <section class="fv-summary">
            <span class="fv-summary__icon"><el-icon><Document /></el-icon></span>
            <div><strong>{{ current?.name || '未选择文件' }}</strong><span>{{ current ? fileKind(current) + ' 文档' : '等待文件加载' }}</span></div>
          </section>

          <section class="fv-section">
            <h4>基本元数据</h4>
            <dl class="fv-facts">
              <div v-for="fact in metadataItems" :key="fact.label">
                <dt>{{ fact.label }}</dt>
                <dd :title="fact.value">{{ fact.value }}</dd>
              </div>
            </dl>
          </section>

          <section class="fv-access">
            <div class="fv-access__head"><span class="fv-access__icon"><el-icon><Lock /></el-icon></span><div><strong>只读访问</strong><span>{{ accessInfo.source || '文件预览' }}</span></div></div>
            <p>{{ accessInfo.note || '本次仅预览文件内容，不修改原始文件。' }}</p>
            <div :class="['fv-access__record', { 'is-recorded': accessInfo.recorded }]">
              <el-icon><CircleCheck v-if="accessInfo.recorded" /><Clock v-else /></el-icon>
              <span>{{ accessInfo.recorded ? '访问与取流留痕由服务端记录' : '当前来源未接入访问留痕' }}</span>
            </div>
            <small>本次打开：{{ openedAt }}</small>
          </section>
        </div>
      </aside>
    </div>
  </el-dialog>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { OpenFileViewer } from '@open-file-viewer/vue'
import {
  imagePlugin,
  videoPlugin,
  audioPlugin,
  textPlugin,
  pdfPlugin,
  officePlugin,
  archivePlugin,
  fallbackPlugin
} from '@open-file-viewer/core'
import pdfWorkerSrc from 'pdfjs-dist/build/pdf.worker.mjs?url'
import {
  Loading, WarningFilled, Document, Picture, Lock, InfoFilled, Close,
  ArrowRight, Back, Right, View, CircleCheck, Clock
} from '@element-plus/icons-vue'
import { store } from '@/api/http'

const plugins = [
  imagePlugin(),
  videoPlugin(),
  audioPlugin(),
  textPlugin(),
  pdfPlugin({ workerSrc: pdfWorkerSrc }),
  officePlugin(),
  archivePlugin(),
  fallbackPlugin()
]

const DOWNLOAD_PATHS = [
  '/api/tenant/archive/file/download?token=',
  '/api/tenant/system/file/download?token=',
]

const visible = ref(false)
const title = ref('文件预览')
const files = ref([])
const activeIndex = ref(0)
const infoVisible = ref(true)
const viewerTheme = ref('light')
const retrying = ref(false)
const openedAt = ref('')
const accessDefaults = ref({})
const openVersion = ref(0)

const current = computed(() => files.value[activeIndex.value] || null)
const accessInfo = computed(() => ({
  mode: '只读预览',
  recorded: false,
  ...accessDefaults.value,
  ...(current.value?.options?.access || {}),
}))
const metadataItems = computed(() => {
  const item = current.value
  if (!item) return [{ label: '状态', value: '等待文件' }]
  return [
    { label: '文件名称', value: item.name || '未命名附件' },
    { label: '卷内顺序', value: item.options.seqNo == null ? '—' : `第 ${item.options.seqNo} 件` },
    { label: '文件类型', value: fileType(item) },
    { label: '文件大小', value: formatBytes(item.options.fileSize ?? item.file?.size) },
    { label: '内容摘要', value: item.options.fileMd5 || item.options.contentHash || '未提供' },
    { label: '文件来源', value: item.options.source || '统一预览入口' },
  ]
})

function optionsFor(id, index, opts) {
  const base = Array.isArray(opts) ? (opts[index] || {}) : (opts || {})
  if (!Array.isArray(opts) && Object.prototype.hasOwnProperty.call(base, String(id))) {
    return { ...base, ...base[id] }
  }
  return { ...base }
}

function fileExtension(item) {
  const name = item?.name || ''
  const match = name.match(/\.([a-z0-9]+)$/i)
  return match ? match[1].toUpperCase() : ''
}

function fileKind(item) {
  const extension = fileExtension(item)
  if (['PNG', 'JPG', 'JPEG', 'GIF', 'WEBP', 'BMP', 'SVG'].includes(extension) || item?.file?.type?.startsWith('image/')) return 'IMAGE'
  if (extension === 'PDF' || item?.file?.type?.includes('pdf')) return 'PDF'
  if (['DOC', 'DOCX', 'XLS', 'XLSX', 'PPT', 'PPTX'].includes(extension)) return 'OFFICE'
  if (['ZIP', 'RAR', '7Z'].includes(extension)) return 'ARCHIVE'
  if (['MP4', 'WEBM', 'MOV'].includes(extension) || item?.file?.type?.startsWith('video/')) return 'VIDEO'
  if (['MP3', 'WAV', 'OGG'].includes(extension) || item?.file?.type?.startsWith('audio/')) return 'AUDIO'
  if (['TXT', 'CSV', 'JSON', 'XML', 'LOG', 'MD'].includes(extension) || item?.file?.type?.startsWith('text/')) return 'TEXT'
  return 'FILE'
}

function fileType(item) {
  const extension = fileExtension(item)
  return extension || item?.file?.type || fileKind(item)
}

function formatBytes(value) {
  const size = Number(value)
  if (!Number.isFinite(size) || size <= 0) return '未知'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

function itemIndexLabel(index) {
  return `${String(index + 1).padStart(2, '0')} / ${String(files.value.length).padStart(2, '0')}`
}

async function fetchBlob(paths, withAuth = false) {
  let lastError = null
  for (const path of paths) {
    try {
      const headers = { Accept: '*/*' }
      if (withAuth && store.token) headers.Authorization = `Bearer ${store.token}`
      const response = await fetch(path, { credentials: 'include', headers })
      if (!response.ok) {
        lastError = new Error(`取流失败（HTTP ${response.status}）`)
        continue
      }
      if (response.headers.get('content-type')?.includes('application/json')) {
        const body = await response.json().catch(() => null)
        if (body && body.code !== 0) {
          lastError = new Error(body.msg || '文件取流失败')
          continue
        }
      }
      const blob = await response.blob()
      if (!blob.size) {
        lastError = new Error('文件内容为空')
        continue
      }
      return { blob, mime: response.headers.get('content-type')?.split(';')[0].trim() || blob.type || '' }
    } catch (error) {
      lastError = error
    }
  }
  throw lastError || new Error('取流失败')
}

async function toFile(id, options) {
  if (id instanceof File) return { name: options.name || id.name || '文件', file: id }
  if (options.url) {
    const sameOrigin = new URL(options.url, window.location.origin).origin === window.location.origin
    const { blob, mime } = await fetchBlob([options.url], sameOrigin)
    const name = options.name || '未命名附件'
    return { name, file: new File([blob], name, { type: mime || undefined }) }
  }
  if (!options.tokenProvider) throw new Error('缺少取流方式：请传 File 对象、url 或 tokenProvider')
  const token = await options.tokenProvider(id)
  if (!token) throw new Error('取流令牌签发失败')
  const { blob, mime } = await fetchBlob(DOWNLOAD_PATHS.map(path => path + token))
  const name = options.name || '未命名附件'
  return { name, file: new File([blob], name, { type: mime || undefined }) }
}

function releaseThumbnail(item) {
  if (!item?.thumb) return
  URL.revokeObjectURL(item.thumb)
  item.thumb = ''
}

function releaseThumbnails() {
  files.value.forEach(releaseThumbnail)
}

async function createThumbnail(item) {
  releaseThumbnail(item)
  const extension = fileExtension(item)
  if (!['HEIC', 'HEIF', 'TIF', 'TIFF'].includes(extension) && fileKind(item) === 'IMAGE' && item.file) {
    item.thumb = URL.createObjectURL(item.file)
    await new Promise((resolve, reject) => {
      const image = new Image()
      image.onload = resolve
      image.onerror = () => reject(new Error('图片内容损坏或编码不受支持'))
      image.src = item.thumb
    })
  }
}

async function loadItem(item, version) {
  releaseThumbnail(item)
  item.status = 'loading'
  item.error = ''
  item.file = null
  try {
    const loaded = await toFile(item.id, item.options)
    if (version !== openVersion.value) return
    Object.assign(item, loaded)
    item.status = 'ready'
    await createThumbnail(item)
  } catch (error) {
    if (version !== openVersion.value) return
    item.status = 'error'
    item.error = error?.message || String(error)
    console.warn('[FileViewer] 文件加载失败', item.id, error)
  }
}

async function open(fileIds, dialogTitle, opts) {
  const version = ++openVersion.value
  releaseThumbnails()
  title.value = dialogTitle || '文件预览'
  activeIndex.value = 0
  infoVisible.value = window.innerWidth > 900
  viewerTheme.value = document.documentElement.classList.contains('dark') ? 'dark' : 'light'
  openedAt.value = new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  }).format(new Date())
  const common = Array.isArray(opts) ? {} : (opts || {})
  accessDefaults.value = { ...(common.access || {}) }
  const ids = (Array.isArray(fileIds) ? fileIds : [fileIds]).filter(id => id != null)
  files.value = ids.map((id, index) => {
    const options = optionsFor(id, index, opts)
    return {
      id,
      name: id instanceof File ? (id.name || options.name || '文件') : (options.name || '未命名附件'),
      options,
      file: null,
      thumb: '',
      status: 'loading',
      error: '',
    }
  })
  visible.value = true
  await Promise.all(files.value.map(item => loadItem(item, version)))
}

function markReady(item) {
  if (item === current.value && item.status !== 'error') item.status = 'ready'
}

function markError(item, error) {
  if (item !== current.value) return
  item.status = 'error'
  item.error = typeof error === 'string' ? error : (error?.message || '文档渲染失败，请重新加载')
}

async function retryCurrent() {
  if (!current.value) return
  retrying.value = true
  await loadItem(current.value, openVersion.value)
  retrying.value = false
}

function previous() {
  if (activeIndex.value > 0) activeIndex.value -= 1
}

function next() {
  if (activeIndex.value < files.value.length - 1) activeIndex.value += 1
}

function onKeydown(event) {
  if (!visible.value || !files.value.length || event.defaultPrevented) return
  const tag = event.target?.tagName
  if (['INPUT', 'TEXTAREA', 'SELECT'].includes(tag) || event.target?.isContentEditable) return
  if (event.key === 'ArrowLeft') previous()
  if (event.key === 'ArrowRight') next()
}

watch(visible, (value) => {
  if (!value) openVersion.value += 1
})

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  releaseThumbnails()
})

defineExpose({ open })
</script>

<style scoped>
.fv-dialog :deep(.el-dialog__header) { display: none; }
.fv-dialog :deep(.el-dialog__body) { height: 100dvh; padding: 0; overflow: hidden; }
.fv-workspace {
  display: grid;
  grid-template-columns: 224px minmax(0, 1fr) 292px;
  grid-template-rows: 76px minmax(0, 1fr);
  height: 100dvh;
  color: var(--el-text-color-primary);
  background: var(--el-bg-color-page);
}
.fv-topbar {
  grid-column: 1 / -1;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 0 22px;
  background: var(--el-bg-color-overlay);
  border-bottom: 1px solid var(--el-border-color-lighter);
  box-shadow: 0 8px 28px rgba(20, 42, 48, .06);
  z-index: 3;
}
.fv-brand { position: relative; display: grid; place-items: center; width: 42px; height: 44px; color: var(--el-color-primary); }
.fv-brand > .el-icon { position: relative; font-size: 27px; z-index: 1; }
.fv-brand__sheet { position: absolute; inset: 3px 4px; border-radius: 5px; background: var(--el-color-primary-light-8); border: 1px solid var(--el-color-primary-light-5); transform: rotate(-5deg); }
.fv-heading { min-width: 0; flex: 1; }
.fv-eyebrow { display: block; margin-bottom: 3px; color: var(--el-text-color-secondary); font-size: 10px; font-weight: 700; letter-spacing: .16em; }
.fv-heading h2 { margin: 0; font-size: 17px; line-height: 1.35; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.fv-topbar__actions { display: flex; align-items: center; gap: 8px; }
.fv-readonly { flex: 0 0 auto; }
.fv-info-toggle { display: none; }
.fv-files { min-height: 0; display: flex; flex-direction: column; background: var(--el-bg-color-overlay); border-right: 1px solid var(--el-border-color-lighter); }
.fv-files__head { display: flex; align-items: center; justify-content: space-between; padding: 20px 16px 14px; }
.fv-files__head strong { font-size: 14px; }
.fv-files__head span { color: var(--el-text-color-secondary); font-size: 12px; }
.fv-files__scroll { min-height: 0; overflow-y: auto; padding: 0 10px 16px; scrollbar-width: thin; }
.fv-file {
  position: relative;
  display: grid;
  grid-template-columns: 58px minmax(0, 1fr) 16px;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 86px;
  margin-bottom: 8px;
  padding: 10px;
  color: inherit;
  text-align: left;
  background: var(--el-fill-color-blank);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  cursor: pointer;
  transition: border-color .18s ease, background .18s ease, transform .18s ease;
}
.fv-file:hover { border-color: var(--el-color-primary-light-5); background: var(--el-fill-color-light); transform: translateX(2px); }
.fv-file.is-active { border-color: var(--el-color-primary); background: var(--el-color-primary-light-9); box-shadow: inset 3px 0 0 var(--el-color-primary); }
.fv-file.is-error { border-color: var(--el-color-danger-light-5); }
.fv-thumb { position: relative; display: grid; place-items: center; width: 58px; height: 66px; overflow: hidden; border-radius: 5px; background: var(--el-fill-color-light); }
.fv-thumb img { width: 100%; height: 100%; object-fit: cover; }
.fv-thumb__paper { position: absolute; inset: 7px 11px; display: flex; flex-direction: column; align-items: center; padding-top: 7px; color: var(--el-text-color-secondary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color); border-radius: 2px; box-shadow: 0 2px 5px rgba(20, 42, 48, .12); }
.fv-thumb__paper .el-icon { font-size: 15px; }
.fv-thumb__paper b { margin-top: 2px; font-size: 6px; letter-spacing: .04em; }
.fv-thumb__paper i { width: 22px; height: 1px; margin-top: 3px; background: var(--el-border-color); }
.fv-thumb__paper i.is-short { width: 15px; }
.fv-thumb__paper.is-pdf { color: var(--el-color-danger); }
.fv-thumb__paper.is-image { color: var(--el-color-success); }
.fv-thumb__paper.is-office { color: var(--el-color-primary); }
.fv-thumb__fold { position: absolute; top: 0; right: 0; width: 8px; height: 8px; background: var(--el-fill-color-light); border-left: 1px solid var(--el-border-color); border-bottom: 1px solid var(--el-border-color); }
.fv-thumb__loading { position: absolute; inset: 0; display: grid; place-items: center; background: color-mix(in srgb, var(--el-bg-color-overlay) 80%, transparent); }
.fv-file__text { min-width: 0; }
.fv-file__name { display: -webkit-box; overflow: hidden; -webkit-box-orient: vertical; -webkit-line-clamp: 2; font-size: 12px; line-height: 1.5; word-break: break-all; }
.fv-file__meta { display: block; margin-top: 6px; color: var(--el-text-color-secondary); font-size: 10px; }
.fv-file.is-active .fv-file__name { color: var(--el-color-primary); font-weight: 600; }
.fv-file__marker { color: var(--el-color-primary); }
.fv-files__empty { padding: 30px 12px; color: var(--el-text-color-secondary); text-align: center; font-size: 13px; }
.fv-main { min-width: 0; min-height: 0; display: grid; grid-template-rows: 58px minmax(0, 1fr) 38px; }
.fv-document-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 0 20px; border-bottom: 1px solid var(--el-border-color-lighter); background: var(--el-bg-color-overlay); }
.fv-document-head > div:first-child { display: flex; align-items: center; gap: 10px; min-width: 0; }
.fv-document-head strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }
.fv-document-head__index { flex: 0 0 auto; color: var(--el-text-color-secondary); font-size: 11px; font-variant-numeric: tabular-nums; }
.fv-document-nav { display: flex; flex: 0 0 auto; gap: 2px; }
.fv-document-nav :deep(.el-button) { margin-left: 0; }
.fv-stage {
  position: relative;
  min-height: 0;
  overflow: hidden;
  background-color: var(--el-fill-color-light);
  background-image: radial-gradient(var(--el-border-color) .65px, transparent .65px);
  background-size: 18px 18px;
}
.fv-stage :deep(.open-file-viewer) { background: transparent; }
.fv-state { position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 10px; padding: 28px; text-align: center; }
.fv-state strong { font-size: 15px; }
.fv-state > span:last-child, .fv-state p { max-width: 460px; margin: 0; color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.7; }
.fv-state__paper { display: grid; place-items: center; width: 70px; height: 82px; margin-bottom: 8px; color: var(--el-color-primary); font-size: 34px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color); border-radius: 5px; box-shadow: 7px 7px 0 var(--el-color-primary-light-9); transform: rotate(-4deg); }
.fv-state--error .fv-state__paper { color: var(--el-color-danger); box-shadow: 7px 7px 0 var(--el-color-danger-light-9); }
.fv-state--error .el-button { margin-top: 8px; }
.fv-loader { display: flex; gap: 6px; margin-bottom: 14px; }
.fv-loader i { width: 9px; height: 32px; border-radius: 3px; background: var(--el-color-primary-light-5); animation: fv-load 1s ease-in-out infinite alternate; }
.fv-loader i:nth-child(2) { animation-delay: .2s; }
.fv-loader i:nth-child(3) { animation-delay: .4s; }
@keyframes fv-load { to { height: 48px; background: var(--el-color-primary); } }
.fv-stagebar { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 0 20px; color: var(--el-text-color-secondary); background: var(--el-bg-color-overlay); border-top: 1px solid var(--el-border-color-lighter); font-size: 11px; }
.fv-stagebar span { display: flex; align-items: center; gap: 6px; }
.fv-inspector { min-height: 0; overflow-y: auto; background: var(--el-bg-color-overlay); border-left: 1px solid var(--el-border-color-lighter); scrollbar-width: thin; }
.fv-inspector__head { display: flex; align-items: center; justify-content: space-between; padding: 20px 20px 16px; border-bottom: 1px solid var(--el-border-color-lighter); }
.fv-inspector__head h3 { margin: 0; font-size: 16px; }
.fv-inspector__close { display: none; }
.fv-inspector__body { padding: 18px; }
.fv-summary { display: flex; align-items: center; gap: 12px; padding: 14px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.fv-summary__icon { display: grid; place-items: center; flex: 0 0 40px; height: 46px; color: var(--el-color-primary); font-size: 23px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 5px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); }
.fv-summary > div { min-width: 0; }
.fv-summary strong { display: -webkit-box; overflow: hidden; -webkit-box-orient: vertical; -webkit-line-clamp: 2; font-size: 12px; line-height: 1.5; word-break: break-all; }
.fv-summary div span { display: block; margin-top: 5px; color: var(--el-text-color-secondary); font-size: 10px; }
.fv-section { margin-top: 24px; }
.fv-section h4 { margin: 0 0 12px; font-size: 12px; }
.fv-facts { margin: 0; }
.fv-facts > div { display: grid; grid-template-columns: 76px minmax(0, 1fr); gap: 10px; padding: 10px 0; border-bottom: 1px dashed var(--el-border-color-lighter); font-size: 11px; }
.fv-facts dt { color: var(--el-text-color-secondary); }
.fv-facts dd { margin: 0; text-align: right; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; word-break: break-all; }
.fv-access { margin-top: 24px; padding: 15px; background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 10px; }
.fv-access__head { display: flex; align-items: center; gap: 10px; }
.fv-access__icon { display: grid; place-items: center; width: 34px; height: 34px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border-radius: 50%; }
.fv-access__head strong, .fv-access__head div span { display: block; }
.fv-access__head strong { font-size: 12px; }
.fv-access__head div span { margin-top: 3px; color: var(--el-text-color-secondary); font-size: 10px; }
.fv-access p { margin: 12px 0; color: var(--el-text-color-regular); font-size: 11px; line-height: 1.7; }
.fv-access__record { display: flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.5; }
.fv-access__record.is-recorded { color: var(--el-color-success); }
.fv-access small { display: block; margin-top: 12px; padding-top: 10px; color: var(--el-text-color-secondary); border-top: 1px solid var(--el-color-primary-light-7); font-size: 10px; }
@media (max-width: 1100px) {
  .fv-workspace { grid-template-columns: 188px minmax(0, 1fr) 248px; }
  .fv-file { grid-template-columns: 50px minmax(0, 1fr); padding: 8px; }
  .fv-thumb { width: 50px; }
  .fv-file__marker { display: none; }
  .fv-inspector__body { padding: 14px; }
}
@media (max-width: 900px) {
  .fv-workspace { position: relative; grid-template-columns: minmax(0, 1fr); grid-template-rows: 68px 112px minmax(0, 1fr); }
  .fv-topbar { padding: 0 14px; }
  .fv-brand { width: 34px; height: 38px; }
  .fv-heading h2 { font-size: 14px; }
  .fv-eyebrow { font-size: 9px; }
  .fv-info-toggle { display: inline-flex; }
  .fv-readonly { display: none; }
  .fv-files { grid-row: 2; border-right: 0; border-bottom: 1px solid var(--el-border-color-lighter); }
  .fv-files__head { padding: 10px 14px 6px; }
  .fv-files__scroll { display: flex; gap: 8px; overflow-x: auto; overflow-y: hidden; padding: 0 14px 10px; }
  .fv-file { flex: 0 0 190px; min-height: 66px; margin: 0; grid-template-columns: 44px minmax(0, 1fr); }
  .fv-file:hover { transform: none; }
  .fv-thumb { width: 44px; height: 50px; }
  .fv-file__name { -webkit-line-clamp: 1; }
  .fv-file__meta { margin-top: 3px; }
  .fv-main { grid-row: 3; grid-template-rows: 52px minmax(0, 1fr) 34px; }
  .fv-document-head { padding: 0 14px; }
  .fv-document-nav span { display: none; }
  .fv-stagebar { padding: 0 14px; }
  .fv-stagebar span:last-child { display: none; }
  .fv-inspector { position: absolute; top: 68px; right: 0; bottom: 0; z-index: 4; display: none; width: min(320px, 100%); box-shadow: -16px 0 40px rgba(15, 35, 42, .18); }
  .fv-inspector.is-open { display: block; animation: fv-inspector-in .2s ease-out; }
  .fv-inspector__close { display: inline-flex; }
  @keyframes fv-inspector-in { from { opacity: 0; transform: translateX(24px); } }
}
@media (max-width: 520px) {
  .fv-topbar { gap: 8px; }
  .fv-brand { display: none; }
  .fv-heading h2 { max-width: 44vw; }
  .fv-topbar__actions { gap: 2px; }
  .fv-info-toggle { padding: 8px; }
  .fv-info-toggle :deep(.el-button > span) { display: none; }
  .fv-document-head__index { display: none; }
  .fv-stagebar { font-size: 10px; }
}
@media (prefers-reduced-motion: reduce) {
  .fv-file, .fv-loader i, .fv-inspector.is-open { animation: none; transition: none; }
}
</style>
