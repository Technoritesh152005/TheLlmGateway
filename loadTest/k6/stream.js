// Load test: streaming chat requests (stream=true).
//
// k6 cannot read a response piece by piece, so it reports the whole stream as one request:
//   "total time"          = how long the complete stream took
//   "time to first byte"  = when the FIRST chunk arrived (what a user perceives as "it started")
//
//   k6 run -e TARGET=direct  -e RATE=50 loadtest/k6/stream.js
//   k6 run -e TARGET=gateway -e ADMIN_TOKEN=... -e RATE=50 loadtest/k6/stream.js
import http from 'k6/http';
import { check } from 'k6';
import { authHeaders, config, chatUrl, loadOptions, setupKey, summaryOutput } from './lib.js';

export const options = loadOptions();

export function setup() {
  return setupKey();
}

export function run(data) {
  const body = JSON.stringify({
    model: config.model,
    stream: true,
    stream_options: { include_usage: true },
    messages: [{ role: 'user', content: 'Count words' }],
  });
  const response = http.post(chatUrl(), body, { headers: authHeaders(data.key), tags: { name: 'stream' } });
  check(response, {
    'status is 200': (r) => r.status === 200,
    'is an event stream': (r) => String(r.headers['Content-Type'] || '').indexOf('text/event-stream') !== -1,
    // The gateway writes "data:[DONE]" and the fake writes "data: [DONE]": accept both.
    'ends with [DONE]': (r) => typeof r.body === 'string' && /data: ?\[DONE\]/.test(r.body),
  });
}

export function handleSummary(data) {
  return summaryOutput('stream', data);
}
