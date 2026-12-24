<template>
  <div class="archive-room-scene">
    <div v-if="toolbar" class="archive-room__toolbar">
      <slot name="toolbar" />
    </div>
    <svg
      class="archive-room__svg"
      viewBox="0 0 1200 680"
      role="img"
      aria-label="可交互的数字档案室，展示库房、货架与档案盒"
      preserveAspectRatio="xMidYMid meet"
    >
      <defs>
        <linearGradient id="roomFloor" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#f7f8f4" />
          <stop offset="1" stop-color="#dce5df" />
        </linearGradient>
        <linearGradient id="rackMetal" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stop-color="#536b6c" />
          <stop offset=".48" stop-color="#829595" />
          <stop offset="1" stop-color="#405859" />
        </linearGradient>
        <linearGradient id="shelfMetal" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="#a8b4af" />
          <stop offset="1" stop-color="#6b7e7c" />
        </linearGradient>
        <linearGradient id="boxFront" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#dfcfb2" />
          <stop offset="1" stop-color="#c1a77f" />
        </linearGradient>
        <linearGradient id="boxSide" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stop-color="#b69a72" />
          <stop offset="1" stop-color="#8e7353" />
        </linearGradient>
        <linearGradient id="boxTop" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#eadcc3" />
          <stop offset="1" stop-color="#cdb690" />
        </linearGradient>
        <radialGradient id="roomLight">
          <stop offset="0" stop-color="#ffffff" stop-opacity=".86" />
          <stop offset="1" stop-color="#ffffff" stop-opacity="0" />
        </radialGradient>
        <filter id="rackShadow" x="-30%" y="-30%" width="160%" height="180%">
          <feDropShadow dx="0" dy="12" stdDeviation="10" flood-color="#1b3438" flood-opacity=".18" />
        </filter>
        <filter id="boxShadow" x="-40%" y="-40%" width="180%" height="200%">
          <feDropShadow dx="0" dy="5" stdDeviation="3" flood-color="#1b3438" flood-opacity=".24" />
        </filter>
        <pattern id="floorGrid" width="52" height="52" patternUnits="userSpaceOnUse" patternTransform="rotate(28) skewX(-18)">
          <path d="M 52 0 L 0 0 0 52" fill="none" stroke="#6c8580" stroke-opacity=".11" stroke-width="1" />
        </pattern>
        <marker id="locateArrow" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
          <path d="M 0 0 L 10 5 L 0 10 z" fill="#d6a84f" />
        </marker>
      </defs>

      <g class="archive-room__camera" :style="cameraStyle">
      <ellipse cx="610" cy="300" rx="470" ry="290" fill="url(#roomLight)" />
      <polygon points="70,235 775,70 1135,355 410,650" fill="url(#roomFloor)" stroke="#b8c8c0" stroke-width="2" />
      <polygon points="70,235 775,70 1135,355 410,650" fill="url(#floorGrid)" />
      <polygon points="70,235 410,650 410,668 70,253" fill="#b8c8c0" opacity=".48" />
      <polygon points="410,650 1135,355 1135,373 410,668" fill="#aabeb4" opacity=".5" />

      <path
        v-if="focusedRack"
        class="archive-room__route"
        :d="`M 600 640 Q ${focusedRack.x + 137} 500 ${focusedRack.x + 137} ${focusedRack.y + 292}`"
        fill="none"
        stroke="#d6a84f"
        stroke-width="4"
        stroke-linecap="round"
        stroke-dasharray="10 9"
        marker-end="url(#locateArrow)"
      />

      <g opacity=".58" font-family="PingFang SC, Microsoft YaHei, sans-serif" font-size="13" fill="#6e8580">
        <text x="116" y="218">{{ displayRacks[0]?.areaName || '未分区' }}</text>
        <text x="480" y="116">{{ displayRacks[1]?.areaName || '实体库房' }}</text>
        <text x="915" y="350">{{ displayRacks[2]?.areaName || '先查档案，再按完整位置存取' }}</text>
      </g>

      <g
        v-for="rack in displayRacks"
        :key="rack.key"
        :transform="`translate(${rack.x}, ${rack.y})`"
        filter="url(#rackShadow)"
      >
        <g
          class="archive-rack-hit"
          :class="{ 'is-selected': isSelectedRack(rack), 'is-disabled': rack.status === 'DISABLED' }"
          role="button"
          tabindex="0"
          :aria-label="`查看库位 ${rack.shelfCode || '待配置'}，已用 ${rack.usedCount || 0} 盒`"
          @click="emit('selectRack', rack)"
          @keydown.enter="emit('selectRack', rack)"
        >
          <polygon points="16,24 228,24 258,5 46,5" fill="url(#shelfMetal)" stroke="#536b6c" stroke-width="2" />
          <polygon points="228,24 258,5 258,266 228,285" fill="#405859" stroke="#2f4849" stroke-width="2" />
          <rect class="rack-front" x="16" y="24" width="212" height="261" rx="2" fill="url(#rackMetal)" opacity=".34" stroke="#536b6c" stroke-width="2" />
          <rect x="16" y="24" width="12" height="261" fill="url(#rackMetal)" />
          <rect x="216" y="24" width="12" height="261" fill="url(#rackMetal)" />
          <rect x="22" y="22" width="200" height="9" fill="#9dacaa" />
          <rect x="22" y="276" width="200" height="9" fill="#657c7a" />
          <rect v-if="isFocusedRack(rack)" class="archive-rack__focus" x="5" y="13" width="264" height="294" rx="12" />

          <g v-for="layer in 3" :key="layer">
            <rect v-if="isFocusedRack(rack) && props.focusLayer === layer" class="archive-rack__target-layer" x="18" :y="70 + (layer - 1) * 64" width="208" height="22" rx="5" />
            <rect x="22" :y="78 + (layer - 1) * 64" width="200" height="8" fill="url(#shelfMetal)" stroke="#536b6c" />
            <polygon
              :points="`222,${78 + (layer - 1) * 64} 250,${61 + (layer - 1) * 64} 250,${69 + (layer - 1) * 64} 222,${86 + (layer - 1) * 64}`"
              fill="#6e8280"
              stroke="#536b6c"
            />
            <template v-for="slot in 4" :key="slot">
              <g v-if="slot <= rack.slotCount">
                <g
                  v-if="rack.boxes[layer - 1]?.[slot - 1]"
                  :transform="`translate(${35 + (slot - 1) * 46}, ${30 + (layer - 1) * 64})`"
                >
                  <g
                    class="archive-box-hit"
                    :class="{ 'is-selected': selectedBoxNo === rack.boxes[layer - 1][slot - 1].boxNo, 'is-dragging': movingBoxNo === rack.boxes[layer - 1][slot - 1].boxNo }"
                    role="button"
                    tabindex="0"
                    :aria-label="`打开档案盒 ${rack.boxes[layer - 1][slot - 1].boxNo}`"
                    @click.stop="emit('selectBox', { box: rack.boxes[layer - 1][slot - 1], rack })"
                    @keydown.enter="emit('selectBox', { box: rack.boxes[layer - 1][slot - 1], rack })"
                  >
                    <polygon points="0,5 38,5 47,0 9,0" fill="url(#boxTop)" stroke="#9b815d" />
                    <polygon points="38,5 47,0 47,43 38,48" fill="url(#boxSide)" stroke="#9b815d" />
                    <rect class="box-outline" x="0" y="5" width="38" height="43" rx="1" fill="url(#boxFront)" stroke="#a98c64" />
                    <rect x="6" y="14" width="26" height="16" rx="1" fill="#f4efe4" stroke="#b9a988" stroke-width=".8" />
                    <path d="M10 19h18M10 23h12" stroke="#7a7467" stroke-width="1.2" />
                    <rect x="15" y="34" width="8" height="4" rx="1" fill="#6f5a40" opacity=".55" />
                    <rect v-if="rack.boxes[layer - 1][slot - 1].status === 'SEALED'" x="26" y="5" width="5" height="43" fill="#b58b43" opacity=".9" />
                    <circle v-if="rack.boxes[layer - 1][slot - 1].status === 'BORROWED'" cx="6" cy="10" r="3" fill="#b7792b" stroke="#fff2d5" />
                  </g>
                </g>
                <g
                  v-else
                  class="archive-empty-slot"
                  :transform="`translate(${35 + (slot - 1) * 46}, ${30 + (layer - 1) * 64})`"
                  role="button"
                  tabindex="0"
                  aria-label="空位示意，点击为该货架新增档案盒"
                  @click.stop="emit('selectEmpty', { rack, layer: layer - 1, slot: slot - 1 })"
                  @keydown.enter="emit('selectEmpty', { rack, layer: layer - 1, slot: slot - 1 })"
                >
                  <rect x="0" y="5" width="38" height="43" rx="2" fill="rgba(255,255,255,.08)" stroke="#d6e0db" stroke-opacity=".62" stroke-dasharray="4 3" />
                  <path d="M14 26h10M19 21v10" stroke="#d6e0db" stroke-opacity=".72" stroke-width="1.5" />
                </g>
              </g>
            </template>
          </g>

          <g font-family="PingFang SC, Microsoft YaHei, sans-serif" text-anchor="middle">
            <rect class="rack-label-plate" x="72" y="282" width="100" height="26" rx="4" fill="#244648" stroke="#8da19d" />
            <text class="rack-label-text" x="122" y="299" fill="#eef6f2" font-size="11" font-weight="700">{{ rack.shelfCode || '待配置库位' }}</text>
            <text class="rack-label-text" x="122" y="315" fill="#d3e2dc" font-size="9">{{ rack.usedCount || 0 }} / {{ rack.capacity == null ? '不限' : rack.capacity }} 盒</text>
            <text class="rack-label-text" x="122" y="334" fill="#56716e" font-size="10">{{ rack.status === 'DISABLED' ? '已停用' : rack.areaName || '未分区' }}</text>
          </g>
        </g>
      </g>

      <g v-if="!shelves.length" font-family="PingFang SC, Microsoft YaHei, sans-serif" text-anchor="middle">
        <rect x="440" y="570" width="320" height="42" rx="21" fill="rgba(255,255,255,.78)" stroke="#cbd8d1" />
        <text x="600" y="596" fill="#6e8580" font-size="13">尚未配置库位，可先新增货架与档案盒</text>
      </g>
      </g>
    </svg>
    <div v-if="legend" class="archive-room__legend">
      <span><i></i>在架</span>
      <span><i></i>已封</span>
      <span><i></i>待入库</span>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  shelves: { type: Array, default: () => [] },
  boxes: { type: Array, default: () => [] },
  selectedShelfCode: { type: String, default: '' },
  selectedBoxNo: { type: String, default: '' },
  focusCode: { type: String, default: '' },
  focusLayer: { type: Number, default: null },
  movingBoxNo: { type: String, default: '' },
  toolbar: { type: Boolean, default: true },
  legend: { type: Boolean, default: true },
})

const emit = defineEmits(['selectRack', 'selectBox', 'selectEmpty'])

const positions = [
  { x: 92, y: 304 },
  { x: 358, y: 238 },
  { x: 624, y: 172 },
  { x: 888, y: 106 },
]
const compactQuery = window.matchMedia('(max-width: 440px)')
const compactView = ref(compactQuery.matches)
const syncCompactView = () => { compactView.value = compactQuery.matches }
onMounted(() => {
  syncCompactView()
  compactQuery.addEventListener('change', syncCompactView)
})
onBeforeUnmount(() => compactQuery.removeEventListener('change', syncCompactView))

const displayRacks = computed(() => {
  const source = props.shelves.length ? props.shelves.slice(0, 4) : positions.map((position, index) => ({
    key: `placeholder-${index}`,
    shelfCode: '',
    areaName: '',
    capacity: 12,
    usedCount: 0,
    status: 'NORMAL',
    placeholder: true,
    ...position,
  }))

  return source.map((shelf, index) => {
    const rackBoxes = !shelf.id && !shelf.shelfCode ? [] : props.boxes
      .filter((box) => box.status !== 'DESTROYED' && (
        shelf.id != null && box.shelfId != null && String(box.shelfId) === String(shelf.id)
        || !!shelf.shelfCode && !!box.shelfCode && String(box.shelfCode) === String(shelf.shelfCode)
      ))
      .sort((a, b) => Number(a.id) - Number(b.id))
    const configuredCapacity = shelf.capacity == null ? 12 : Math.max(0, Number(shelf.capacity) || 0)
    const slotCount = Math.max(1, Math.min(12, Math.max(configuredCapacity, rackBoxes.length)))
    const layers = Array.from({ length: 3 }, (_, layerIndex) => Array.from({ length: 4 }, (_, slotIndex) => rackBoxes[layerIndex * 4 + slotIndex] || null))
    return {
      ...positions[index],
      ...shelf,
      key: shelf.key || shelf.id || shelf.shelfCode || `rack-${index}`,
      boxes: layers,
      slotCount,
    }
  })
})

const focusedRack = computed(() => props.focusCode
  ? displayRacks.value.find(rack => rack.shelfCode === props.focusCode) || null
  : null)
const cameraStyle = computed(() => {
  if (!focusedRack.value) return { transform: 'translate(0px, 0px) scale(1)' }
  const scale = compactView.value ? 2 : 1.32
  return {
    transform: `translate(${600 - (focusedRack.value.x + 137) * scale}px, ${340 - (focusedRack.value.y + 160) * scale}px) scale(${scale})`,
  }
})

function isSelectedRack(rack) {
  if (props.focusCode && rack.shelfCode === props.focusCode) return true
  if (props.selectedShelfCode && rack.shelfCode === props.selectedShelfCode) return true
  return false
}

function isFocusedRack(rack) {
  return !!props.focusCode && rack.shelfCode === props.focusCode
}
</script>

<style scoped>
.archive-room-scene { position: relative; }
.archive-room__camera { transform-box: view-box; transform-origin: 0 0; transition: transform .72s cubic-bezier(.2, .78, .2, 1); }
.archive-room__route { opacity: .9; animation: archive-route-flow 1.1s linear infinite; }
.archive-rack__focus { fill: rgba(214, 168, 79, .08); stroke: #e2b654; stroke-width: 4; filter: drop-shadow(0 0 10px rgba(226, 182, 84, .72)); animation: archive-focus-pulse 1.8s ease-in-out infinite; }
.archive-rack__target-layer { fill: rgba(255, 211, 112, .18); stroke: #f0c35f; stroke-width: 3; stroke-dasharray: 9 5; animation: archive-route-flow 1.4s linear infinite; }
@keyframes archive-route-flow { to { stroke-dashoffset: -38; } }
@keyframes archive-focus-pulse { 50% { opacity: .55; } }
@media (prefers-reduced-motion: reduce) {
  .archive-room__camera { transition: none; }
  .archive-room__route, .archive-rack__focus, .archive-rack__target-layer { animation: none; }
}
</style>
