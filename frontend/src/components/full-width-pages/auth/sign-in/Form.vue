<script setup lang="ts">
import { t } from '@/i18n'
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '@/api/client'
import { sessionReauthNotice, sessionRestoreError, signIn } from '@/api/session'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import {
  InputGroup,
  InputGroupAddon,
  InputGroupButton,
  InputGroupInput,
} from '@/components/ui/input-group'
import { useFormValidation } from '@/composables/useFormValidation'
import { EyeCloseIcon, EyeIcon } from '@/icons/layout'
import { validateSignIn, type SignInFormData } from './schema'

const showPassword = ref(false)
const submitError = ref('')
const route = useRoute()
const router = useRouter()

const { values, errorOf, touch, handleSubmit, isSubmitting } = useFormValidation<SignInFormData>(
  { username: '', password: '' },
  validateSignIn,
)

const onSubmit = handleSubmit(async ({ username, password }) => {
  submitError.value = ''
  try {
    await signIn({ username: username.trim(), password })
    // The route guard accepts the requested destination only if the new account can open it.
    await router.replace({ name: 'Signin', query: route.query, force: true })
  } catch (error) {
    submitError.value = errorMessage(error, t('登录失败，请稍后重试。'))
  }
})
</script>

<template>
  <form class="space-y-5" novalidate @submit="onSubmit">
    <Alert v-if="sessionReauthNotice" variant="success">
      <AlertDescription>{{ t(sessionReauthNotice) }}</AlertDescription>
    </Alert>
    <Alert v-if="submitError || sessionRestoreError" variant="destructive">
      <AlertDescription>{{ submitError || sessionRestoreError }}</AlertDescription>
    </Alert>

    <Field :data-invalid="Boolean(errorOf('username'))">
      <FieldLabel for="username" class="mb-1.5 block">{{ t('用户名') }}</FieldLabel>
      <Input
        id="username"
        v-model="values.username"
        type="text"
        autocomplete="username"
        :placeholder="t('请输入用户名')"
        :aria-invalid="errorOf('username') ? 'true' : undefined"
        @blur="touch('username')"
      />
      <FieldError :errors="[{ message: errorOf('username') }]" />
    </Field>

    <Field :data-invalid="Boolean(errorOf('password'))">
      <FieldLabel for="password" class="mb-1.5 block">{{ t('密码') }}</FieldLabel>
      <InputGroup>
        <InputGroupInput
          id="password"
          v-model="values.password"
          autocomplete="current-password"
          :type="showPassword ? 'text' : 'password'"
          :placeholder="t('请输入密码')"
          :aria-invalid="errorOf('password') ? 'true' : undefined"
          @blur="touch('password')"
        />
        <InputGroupAddon align="inline-end">
          <InputGroupButton
            size="icon-xs"
            :aria-label="showPassword ? t('隐藏密码') : t('显示密码')"
            class="text-gray-500 dark:text-gray-400"
            @click="showPassword = !showPassword"
          >
            <EyeIcon v-if="showPassword" class="fill-current" />
            <EyeCloseIcon v-else class="fill-current" />
          </InputGroupButton>
        </InputGroupAddon>
      </InputGroup>
      <FieldError :errors="[{ message: errorOf('password') }]" />
    </Field>

    <div>
      <Button class="w-full" size="lg" type="submit" :disabled="isSubmitting">
        {{ isSubmitting ? t('登录中…') : t('登录') }}
      </Button>
    </div>
  </form>
</template>
