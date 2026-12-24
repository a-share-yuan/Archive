const sameId = (left, right) => left != null && right != null && String(left) === String(right)

export function resolveArchiveLocation(archive, boxes = [], shelves = []) {
  if (!archive) return null
  const box = boxes.find(item => sameId(item.id, archive.boxId))
    || boxes.find(item => archive.boxNo && item.boxNo === archive.boxNo)
    || null
  const shelf = shelves.find(item => sameId(item.id, archive.shelfId))
    || shelves.find(item => sameId(item.id, box?.shelfId))
    || shelves.find(item => archive.shelfCode && item.shelfCode === archive.shelfCode)
    || shelves.find(item => box?.shelfCode && item.shelfCode === box.shelfCode)
    || null
  return {
    archive,
    box,
    shelf,
    areaName: archive.areaName || shelf?.areaName || '',
    shelfId: archive.shelfId || box?.shelfId || shelf?.id || null,
    shelfCode: archive.shelfCode || box?.shelfCode || shelf?.shelfCode || '',
    rowNo: archive.rowNo ?? shelf?.rowNo ?? null,
    colNo: archive.colNo ?? shelf?.colNo ?? null,
    layerNo: archive.layerNo ?? shelf?.layerNo ?? null,
    boxId: archive.boxId || box?.id || null,
    boxNo: archive.boxNo || box?.boxNo || '',
  }
}

export function archiveLocationText(location) {
  if (!location) return '实物位置待同步'
  if (location.archive?.carrierType === 'ELECTRONIC') return '电子载体 · 无实体货位'
  if (!location.shelfCode && location.archive?.paperLocation) return `原件存放：${location.archive.paperLocation}`
  const parts = [
    location.areaName || '库房待登记',
    location.shelfCode || '货架待登记',
    `第 ${location.rowNo ?? '—'} 排`,
    `第 ${location.colNo ?? '—'} 列`,
    `第 ${location.layerNo ?? '—'} 层`,
    location.boxNo ? `盒号 ${location.boxNo}` : '盒号待登记',
  ]
  return parts.join(' · ')
}

export function archiveLocationRoute(location) {
  if (!location) return []
  if (location.archive?.carrierType === 'ELECTRONIC') return []
  if (!location.shelfCode && location.archive?.paperLocation) return []
  return [
    { label: '库房', value: location.areaName || '待登记' },
    { label: '货架', value: location.shelfCode || '待登记' },
    { label: '排', value: location.rowNo ?? '—' },
    { label: '列', value: location.colNo ?? '—' },
    { label: '层', value: location.layerNo ?? '—' },
    { label: '档案盒', value: location.boxNo || '待登记' },
  ]
}
