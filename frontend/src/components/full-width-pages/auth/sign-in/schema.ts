import { t } from '@/i18n'
export interface SignInFormData {
  username: string
  password: string
}

export const validateSignIn = (data: SignInFormData) => {
  const errors: Partial<Record<keyof SignInFormData, string>> = {}
  if (!data.username.trim()) errors.username = t('请输入用户名')
  if (!data.password.trim()) errors.password = t('请输入密码')
  return errors
}
