const labels: Record<string, string> = {
  NOT_REQUIRED: '无需处理', NOT_CONFIGURED: '未启用复识', QUEUED: '待识别', SUBMITTED: '已派发',
  RECOGNIZED: '识别成功', UNCONFIRMED: '无法确认', FAILED: '处理失败', PENDING: '待人工复核',
  WAITING_RECOGNITION: '等待复识', CONFIRMED: '已确认', READY: '待执行', RUNNING: '执行中',
  ALGORITHM: '算法识别', DISPATCH: '派发复识', CALLBACK: '回传结果', PUBLISH: '上报预警'
};

export const label = (key?: string) => key ? (labels[key] || key) : '—';
export const tag = (key?: string) => ['FAILED', 'UNCONFIRMED'].includes(key || '') ? 'danger' :
  ['RECOGNIZED', 'CONFIRMED'].includes(key || '') ? 'success' :
  ['PENDING', 'QUEUED', 'READY', 'SUBMITTED', 'WAITING_RECOGNITION', 'RUNNING'].includes(key || '') ? 'warning' : 'info';

export function time(input?: string) {
  if (!input) return '—';
  const source = input.replace(' ', 'T');
  const parsed = new Date(/Z$|[+-]\d{2}:\d{2}$/.test(source) ? source : source + 'Z');
  return Number.isNaN(parsed.getTime()) ? input : new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
  }).format(parsed);
}

export const percent = (input?: number) => input == null ? '' : '(' + Math.round(Number(input) * 100) + '%)';
