<template>
  <main class="login-shell">
    <div class="login-brand"><span class="brand-mark"><el-icon><Monitor /></el-icon></span> 治超现场管理</div>
    <section class="login-panel" aria-labelledby="login-title">
      <span class="panel-icon"><el-icon><Lock /></el-icon></span>
      <h1 id="login-title">{{ title }}</h1>
      <p>使用统一身份认证登录管理端。</p>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
      <el-button class="login-button" type="primary" size="large" :loading="loading" @click="start">
        统一身份认证登录 <el-icon class="el-icon--right"><ArrowRight /></el-icon>
      </el-button>
      <a class="back" href="/">返回系统入口</a>
    </section>
  </main>
</template>

<script setup lang="ts">
import { ArrowRight, Lock, Monitor } from '@element-plus/icons-vue';
import { setToken } from '@/utils/auth';
import { useUserStore } from '@/store/modules/user';

const title = import.meta.env.VITE_APP_TITLE;
const api = import.meta.env.VITE_APP_BASE_API;
const locationPath = import.meta.env.VITE_APP_CONTEXT_PATH;
const route = useRoute();
const router = useRouter();
const loading = ref(false);
const error = ref(route.query.error ? '认证未完成，请重新登录。' : '');

function start() {
  const target = route.query.redirect;
  if (typeof target === 'string' && target.startsWith('/') && !target.startsWith('//') && !target.includes('\\')) {
    sessionStorage.setItem(locationPath + 'redirect', target);
  }
  window.location.assign(api + '/traffic/oauth/traffic');
}

onMounted(async () => {
  if (route.query.continue !== '1') return;
  loading.value = true;
  try {
    const response = await fetch(api + '/traffic/exchange', { method: 'POST', headers: { 'X-Traffic-Login': '1' } });
    const result = response.ok ? await response.json() : null;
    if (result?.code !== 200 || !result.data?.access_token) {
      throw new Error(result?.msg || '登录会话失效，请重新登录。');
    }
    setToken(result.data.access_token);
    useUserStore().token = result.data.access_token;
    const target = sessionStorage.getItem(locationPath + 'redirect');
    sessionStorage.removeItem(locationPath + 'redirect');
    await router.replace(target || '/');
  } catch (exception) {
    error.value = exception instanceof Error ? exception.message : '登录失败，请稍后再试。';
  } finally {
    loading.value = false;
  }
});
</script>

<style scoped>
.login-shell {
  min-height: 100vh; display: grid; align-content: center; justify-items: center; gap: 26px; padding: 24px;
  background: radial-gradient(ellipse at 12% 0%, #e0edff, transparent 55%), #f4f7fb; color: #10243d;
  font-family: "Noto Sans SC", "Microsoft YaHei", sans-serif;
}
.login-brand { font-size: 16px; font-weight: 650; display: flex; align-items: center; gap: 9px; }
.brand-mark, .panel-icon { display: grid; place-items: center; background: #e6efff; color: #245aba; border-radius: 10px; }
.brand-mark { width: 32px; height: 32px; } .panel-icon { width: 46px; height: 46px; font-size: 22px; }
.login-panel { width: min(100%, 420px); padding: 37px; box-sizing: border-box; background: #fff; border: 1px solid #e0e8f2;
  border-radius: 17px; box-shadow: 0 16px 52px #16355413; }
.login-panel h1 { letter-spacing: .01em; font-size: 26px; margin: 19px 0 6px; }
.login-panel p { color: #52657f; margin: 0 0 23px; }
.login-button { width: 100%; margin-top: 12px; }
.back { display: block; color: #425b7d; margin-top: 22px; text-align: center; font-size: 14px; }
</style>
