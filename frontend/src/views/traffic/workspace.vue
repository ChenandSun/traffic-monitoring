<template>
  <main class="workspace">
    <header class="workspace-header">
      <div>
        <h1>{{ bypass ? '绕行预警' : '车脸复识任务' }}</h1>
        <p>{{ bypass ? '查看现场预警、车辆原始证据和号牌复核进度。' : '查看识别任务、候选号牌和处理结果。' }}</p>
      </div>
      <el-button :icon="RefreshRight" :loading="loading" @click="load">刷新</el-button>
    </header>

    <div class="metrics">
      <div v-for="metric in metrics" :key="metric.key" class="metric">
        <span>{{ metric.label }}</span>
        <strong>{{ summary[metric.key] ?? '—' }}</strong>
      </div>
    </div>

    <section class="records">
      <div class="records-toolbar">
        <h2>{{ bypass ? '预警记录' : '任务记录' }}</h2>
        <el-form inline @submit.prevent="search">
          <el-form-item>
            <el-input v-model="query.q" clearable :placeholder="bypass ? '流水号、号牌或点位' : '任务编号、业务编号或号牌'" />
          </el-form-item>
          <el-form-item>
            <el-select v-model="query.status" clearable placeholder="识别状态" style="width: 135px">
              <el-option v-for="item in statuses" :key="item" :label="label(item)" :value="item" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="bypass">
            <el-select v-model="query.reviewStatus" clearable placeholder="复核状态" style="width: 130px">
              <el-option v-for="item in reviewStatuses" :key="item" :label="label(item)" :value="item" />
            </el-select>
          </el-form-item>
          <el-button type="primary" native-type="submit" :icon="Search">查询</el-button>
        </el-form>
      </div>

      <el-table v-loading="loading" :data="rows" row-key="id" :empty-text="error || '暂无记录'">
        <el-table-column :label="bypass ? '来源流水号' : '业务编号'" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">{{ bypass ? row.sourceEventId : row.externalId }}</template>
        </el-table-column>
        <el-table-column v-if="bypass" prop="location" label="检测点位" min-width="145" show-overflow-tooltip />
        <el-table-column :label="bypass ? '发生时间' : '接收时间'" min-width="175">
          <template #default="{ row }">{{ time(bypass ? row.occurredAt : row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="初识号牌" min-width="110">
          <template #default="{ row }">{{ row.originalPlate || '—' }}</template>
        </el-table-column>
        <el-table-column label="复识号牌" min-width="110">
          <template #default="{ row }">{{ (bypass ? row.recognizedPlate : row.plate) || '—' }}</template>
        </el-table-column>
        <el-table-column label="识别状态" min-width="110">
          <template #default="{ row }"><el-tag :type="tag(row.recognitionStatus || row.status)">{{ label(row.recognitionStatus || row.status) }}</el-tag></template>
        </el-table-column>
        <el-table-column v-if="bypass" label="复核状态" min-width="110">
          <template #default="{ row }"><el-tag :type="tag(row.reviewStatus)">{{ label(row.reviewStatus) }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="88" fixed="right">
          <template #default="{ row }"><el-button link type="primary" @click="open(row.id)">详情</el-button></template>
        </el-table-column>
      </el-table>
      <div class="records-pagination">
        <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :page-sizes="[20, 50, 100]"
          :total="total" layout="total, sizes, prev, pager, next" @change="load" />
      </div>
    </section>

    <el-drawer v-model="visible" :title="bypass ? '预警详情' : '任务详情'" :size="drawerWidth" @closed="clearImage">
      <section v-loading="detailLoading">
        <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" />
        <template v-if="detail">
          <el-descriptions :column="1" border>
            <el-descriptions-item label="记录编号">{{ detail.id }}</el-descriptions-item>
            <el-descriptions-item :label="bypass ? '来源流水号' : '原业务编号'">{{ detail.sourceEventId || detail.externalId }}</el-descriptions-item>
            <el-descriptions-item v-if="bypass" label="检测点位">{{ detail.location }}</el-descriptions-item>
            <el-descriptions-item label="初识号牌">{{ detail.originalPlate || '—' }} {{ percent(detail.originalConfidence) }}</el-descriptions-item>
            <el-descriptions-item label="复识号牌">{{ detail.recognizedPlate || detail.plate || '—' }} {{ percent(detail.recognizedConfidence ?? detail.confidence) }}</el-descriptions-item>
            <el-descriptions-item label="识别状态">{{ label(detail.recognitionStatus || detail.status) }}</el-descriptions-item>
            <el-descriptions-item v-if="detail.error || detail.recognitionError" label="失败原因">{{ detail.error || detail.recognitionError }}</el-descriptions-item>
            <el-descriptions-item v-if="bypass" label="复核状态">{{ label(detail.reviewStatus) }}</el-descriptions-item>
            <el-descriptions-item v-if="detail.reviewedBy" label="人工复核">
              {{ detail.verifiedPlate || '无法确认' }} · {{ detail.reviewedBy }} · {{ time(detail.reviewedAt) }}<br />{{ detail.reviewReason }}
            </el-descriptions-item>
          </el-descriptions>
          <div class="evidence">
            <h3>车辆原图</h3>
            <img v-if="imageSrc" :src="imageSrc" alt="车辆原始证据" />
            <el-empty v-else :image-size="60" description="暂无可预览图片" />
          </div>
          <div v-if="(bypass && detail.recognitionStatus === 'FAILED' && !detail.reviewedBy) ||
            (!bypass && detail.origin === 'EXTERNAL' && detail.status === 'FAILED')" class="retry">
            <el-button v-hasPermi="[bypass ? 'traffic:warning:review' : 'traffic:face:retry']"
              :loading="saving" @click="retry">重新识别</el-button>
          </div>
          <section v-if="bypass" v-hasPermi="['traffic:warning:review']" class="review">
            <h3>人工复核</h3>
            <el-form label-position="top" @submit.prevent="submitReview">
              <el-form-item label="处理结论">
                <el-radio-group v-model="review.decision">
                  <el-radio-button value="CONFIRMED">确认号牌</el-radio-button>
                  <el-radio-button value="UNCONFIRMED">无法确认</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item v-if="review.decision === 'CONFIRMED'" label="确认号牌" required>
                <el-input v-model="review.plate" maxlength="20" />
              </el-form-item>
              <el-form-item label="复核原因" required>
                <el-input v-model="review.reason" type="textarea" maxlength="250" show-word-limit />
              </el-form-item>
              <el-button type="primary" native-type="submit" :loading="saving"
                :disabled="!review.reason.trim() || (review.decision === 'CONFIRMED' && !review.plate.trim())">保存复核</el-button>
            </el-form>
          </section>
        </template>
      </section>
    </el-drawer>
  </main>
</template>

<script setup lang="ts">
import { RefreshRight, Search } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import request, { globalHeaders } from '@/utils/request';
import { getToken } from '@/utils/auth';
import { label, time, tag, percent } from './format';

interface RecordDetail {
  id: string; sourceEventId?: string; externalId?: string; location?: string; occurredAt?: string; createdAt?: string;
  originalPlate?: string; originalConfidence?: number; recognizedPlate?: string; recognizedConfidence?: number;
  recognitionStatus?: string; reviewStatus?: string; status?: string; plate?: string; confidence?: number;
  image?: string; origin?: string; error?: string; recognitionError?: string; revision?: string;
  verifiedPlate?: string; reviewedBy?: string; reviewedAt?: string; reviewReason?: string;
}

const bypass = import.meta.env.VITE_TRAFFIC_SYSTEM === 'bypass';
const endpoint = '/traffic/admin/' + (bypass ? 'warnings' : 'tasks');
const statuses = bypass
  ? ['NOT_REQUIRED', 'QUEUED', 'SUBMITTED', 'RECOGNIZED', 'UNCONFIRMED', 'FAILED', 'NOT_CONFIGURED']
  : ['QUEUED', 'RECOGNIZED', 'UNCONFIRMED', 'FAILED'];
const reviewStatuses = ['PENDING', 'WAITING_RECOGNITION', 'CONFIRMED', 'UNCONFIRMED', 'NOT_REQUIRED'];
const metrics = [
  { key: 'today', label: bypass ? '今日接收预警（UTC）' : '今日接收任务（UTC）' },
  { key: 'working', label: '待识别' }, { key: 'pending', label: bypass ? '待人工复核' : '号牌未确认' },
  { key: 'failed', label: '处理失败' },
];
const summary = ref<Record<string, number>>({});
const query = reactive({ q: '', status: '', reviewStatus: '', page: 1, size: 20 });
const total = ref(0);
const rows = ref<RecordDetail[]>([]);
const loading = ref(false);
const error = ref('');
const visible = ref(false);
const detail = ref<RecordDetail>();
const detailLoading = ref(false);
const detailError = ref('');
const saving = ref(false);
const imageSrc = ref('');
const review = reactive({ decision: 'CONFIRMED', plate: '', reason: '' });
const drawerWidth = computed(() => 'min(100vw, 560px)');
let listVersion = 0;
let detailVersion = 0;

async function load() {
  const version = ++listVersion;
  loading.value = true;
  error.value = '';
  try {
    const [page, counts] = await Promise.all([
      request.get(endpoint, { params: { ...query } }), request.get('/traffic/admin/summary')
    ]);
    if (version !== listVersion) return;
    rows.value = page.data.records;
    total.value = Number(page.data.total);
    summary.value = counts.data;
  } catch {
    if (version === listVersion) {
      rows.value = [];
      total.value = 0;
      error.value = '加载失败，请刷新重试';
    }
  } finally {
    if (version === listVersion) loading.value = false;
  }
}

function search() {
  query.page = 1;
  void load();
}

function clearImage() {
  ++detailVersion;
  if (imageSrc.value) URL.revokeObjectURL(imageSrc.value);
  imageSrc.value = '';
}

async function open(id: string) {
  clearImage();
  const version = detailVersion;
  visible.value = true;
  detail.value = undefined;
  detailError.value = '';
  detailLoading.value = true;
  try {
    const response = await request.get(endpoint + '/' + id);
    if (version !== detailVersion) return;
    detail.value = response.data;
    review.plate = detail.value?.verifiedPlate || detail.value?.recognizedPlate || detail.value?.originalPlate || '';
    review.decision = 'CONFIRMED';
    review.reason = '';
    if (detail.value?.image) {
      const image = await fetch(import.meta.env.VITE_APP_BASE_API + endpoint + '/' + id + '/image', {
        headers: { ...globalHeaders(), Authorization: 'Bearer ' + getToken() }
      });
      if (image.ok && image.headers.get('content-type')?.startsWith('image/')) {
        const blob = await image.blob();
        if (version === detailVersion) imageSrc.value = URL.createObjectURL(blob);
      }
    }
  } catch {
    if (version === detailVersion) detailError.value = '详情加载失败，请重新打开。';
  } finally {
    if (version === detailVersion) detailLoading.value = false;
  }
}

async function action(suffix: string, data?: object) {
  const id = detail.value?.id;
  if (!id || saving.value) return;
  saving.value = true;
  try {
    await request.post(endpoint + '/' + id + suffix, data);
    ElMessage.success(suffix === '/review' ? '复核已保存' : '任务已重新派发');
    if (visible.value && detail.value?.id === id) await open(id);
    await load();
  } catch {
    detailError.value = '操作未完成，请确认记录是否已由其他用户更新。';
  } finally {
    saving.value = false;
  }
}

function submitReview() {
  void action('/review', { ...review, revision: detail.value?.revision });
}

function retry() {
  void action('/retry');
}

onMounted(load);
onUnmounted(clearImage);
</script>

<style scoped>
.workspace { max-width: 1570px; margin: auto; padding: 27px; color: var(--el-text-color-primary); }
.workspace-header { display: flex; justify-content: space-between; align-items: start; gap: 16px; margin-bottom: 22px; }
h1, h2, h3 { margin: 0; } h1 { font-size: 25px; } h2 { font-size: 17px; } h3 { font-size: 16px; }
.workspace-header p { color: var(--el-text-color-secondary); margin: 8px 0 0; }
.metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin-bottom: 20px; }
.metric, .records { background: var(--el-bg-color); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; }
.metric { padding: 16px 19px; color: var(--el-text-color-secondary); min-width: 0; }
.metric strong { display: block; font-size: 27px; margin-top: 7px; color: var(--el-text-color-primary); }
.records-toolbar { padding: 17px; display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 12px; }
.records-toolbar .el-form { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.records-toolbar .el-form-item { margin: 0; }
.records-pagination { padding: 16px; overflow-x: auto; display: flex; justify-content: flex-end; }
.evidence, .review { margin-top: 20px; } .evidence img { width: 100%; max-height: 340px; object-fit: contain; margin-top: 10px; }
.retry { margin-top: 12px; } .review h3 { margin-bottom: 12px; }
@media (max-width: 720px) { .workspace { padding: 15px; } .metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); } .records-pagination { justify-content: flex-start; } }
</style>
