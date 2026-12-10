<template>
  <main class="queue">
    <header>
      <div><h1>后台任务队列</h1><p>查看派发、算法识别、结果回传和上报任务的执行情况。</p></div>
      <el-button :icon="RefreshRight" :loading="loading" @click="load">刷新</el-button>
    </header>
    <el-table v-loading="loading" :data="records" :empty-text="error || '当前无待执行或失败任务'">
      <el-table-column label="任务类型" min-width="125">
        <template #default="{ row }">{{ label(row.kind) }}</template>
      </el-table-column>
      <el-table-column prop="reference_id" label="业务记录编号" min-width="220" show-overflow-tooltip />
      <el-table-column label="队列状态" min-width="115">
        <template #default="{ row }"><el-tag :type="tag(row.status)">{{ label(row.status) }}</el-tag></template>
      </el-table-column>
      <el-table-column prop="attempts" label="尝试次数" width="100" />
      <el-table-column label="下次执行" min-width="160">
        <template #default="{ row }">{{ row.status === 'READY' ? time(row.next_run) : '—' }}</template>
      </el-table-column>
      <el-table-column prop="last_error" label="最近错误" min-width="190" show-overflow-tooltip />
    </el-table>
    <el-pagination v-model:current-page="page" :page-size="20" :total="total" layout="total, prev, pager, next" @change="load" />
  </main>
</template>
<script setup lang="ts">
import { RefreshRight } from '@element-plus/icons-vue';
import request from '@/utils/request';
import { label, tag, time } from './format';
const page = ref(1);
const total = ref(0);
const records = ref([]);
const error = ref('');
const loading = ref(false);
async function load() {
  loading.value = true;
  error.value = '';
  try {
    const response = await request.get('/traffic/admin/queue', { params: { page: page.value, size: 20 } });
    records.value = response.data.records;
    total.value = Number(response.data.total);
  } catch {
    records.value = [];
    error.value = '任务队列加载失败';
  } finally {
    loading.value = false;
  }
}
onMounted(load);
</script>
<style scoped>
.queue { padding: 27px; } header { display: flex; align-items: start; justify-content: space-between; gap: 12px; margin-bottom: 20px; }
h1 { margin: 0; font-size: 25px; } p { margin: 8px 0 0; color: var(--el-text-color-secondary); }
.el-pagination { margin-top: 16px; justify-content: flex-end; }
</style>
