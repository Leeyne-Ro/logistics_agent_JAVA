import './assets/main.css'

import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { initRTL } from './composables/useRTL'

initRTL()

const app = createApp(App)

app.use(router)

app.mount('#app')
