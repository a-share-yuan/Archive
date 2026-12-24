<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <el-card>
    <template #header>
      <div style="display:flex; align-items:center; gap:10px">
        <el-icon :size="20" color="#909399"><WarningFilled /></el-icon>
        <b>页面不存在</b>
      </div>
    </template>
    <p style="color:#909399; font-size:13px; line-height:1.8">
      你访问的地址 {{ route.path }} 不在会计档案系统的路由表内。<br />
      可用的入口：凭证穿透 / 归档整理 / 档案库 / 借阅利用 / 鉴定销毁 / 库位与档案盒 / 归档规则。
    </p>
    <el-button type="primary" @click="$router.push('/voucher/trace')">返回凭证穿透</el-button>
  </el-card>
</template>

<script setup>
import { useRoute } from 'vue-router'
import { WarningFilled } from '@element-plus/icons-vue'

const route = useRoute()
</script>
