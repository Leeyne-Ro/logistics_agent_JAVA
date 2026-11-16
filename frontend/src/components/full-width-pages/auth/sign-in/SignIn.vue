<script setup lang="ts">
import { t } from '@/i18n'
import SignInFormFields from './Form.vue'
import SignInHeader from './Header.vue'
</script>

<template>
  <div class="flex w-full flex-1 flex-col lg:w-1/2">
    <div class="mx-auto flex w-full max-w-md flex-1 flex-col justify-center p-6">
      <SignInHeader :title="t('登录')" :description="t('请输入你的用户名和密码。')" />
      <SignInFormFields />
    </div>
  </div>
</template>
