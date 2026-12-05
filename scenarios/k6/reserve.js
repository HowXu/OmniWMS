import http from 'k6/http';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

const reserved = new Counter('reserved');
const insufficient = new Counter('insufficient');
const unexpected = new Counter('unexpected');

export const options = {
  scenarios: { burst: { executor: 'per-vu-iterations', vus: 100, iterations: 1, maxDuration: '30s' } },
  thresholds: { reserved: ['count==10'], insufficient: ['count==90'], unexpected: ['count==0'] },
};

export default function () {
  const orderId = 10001 + exec.scenario.iterationInTest;
  const response = http.post(__ENV.BASE_URL + '/api/reservations',
    JSON.stringify({ orderId, warehouseId: 1, locationId: 11, skuId: 21, quantity: 1 }),
    { headers: { 'Content-Type': 'application/json' }, timeout: '10s' });
  let status;
  if (response.status === 200) {
    try {
      const body = response.json();
      if (body.orderId === orderId) status = body.status;
    } catch (_) { /* malformed response counts as unexpected */ }
  }
  reserved.add(Number(status === 'RESERVED'));
  insufficient.add(Number(status === 'INSUFFICIENT'));
  unexpected.add(Number(status !== 'RESERVED' && status !== 'INSUFFICIENT'));
}

export function handleSummary(data) {
  const m = data.metrics;
  return { stdout: JSON.stringify({ requests: m.http_reqs.values.count,
    reserved: m.reserved.values.count, insufficient: m.insufficient.values.count,
    unexpected: m.unexpected.values.count, p95_ms: m.http_req_duration.values['p(95)'] }) + '\n' };
}
