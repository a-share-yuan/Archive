import { ref, computed } from 'vue'
import { getEnabledArchiveTypes } from '../api/archiveType'

const cache = ref([])
const loaded = ref(false)
let loadingPromise = null

export function useArchiveTypes() {
  async function load(force = false) {
    if (loaded.value && !force) return cache.value
    if (loadingPromise) return loadingPromise
    loadingPromise = getEnabledArchiveTypes().then((data) => {
      cache.value = data || []
      loaded.value = true
      loadingPromise = null
      return cache.value
    }).catch(() => {
      loadingPromise = null
      return []
    })
    return loadingPromise
  }

  const types = computed(() => cache.value)
  const typeMap = computed(() => {
    const m = {}
    for (const t of cache.value) {
      m[t.typeCode] = t.label
    }
    return m
  })

  function label(typeCode) {
    return typeMap.value[typeCode] || typeCode || '—'
  }

  return { types, typeMap, label, load, loaded }
}