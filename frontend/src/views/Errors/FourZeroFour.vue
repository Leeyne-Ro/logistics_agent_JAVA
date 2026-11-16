<script setup lang="ts">
import { t } from '@/i18n'
import Error404 from '@/components/full-width-pages/pages/error-404'
</script>

<template>
  <div>
    <Error404
      :title="t('页面未找到')"
      :description="t('请检查访问地址。')"
      :home-link-text="t('返回首页')"
    />
  </div>
</template>
