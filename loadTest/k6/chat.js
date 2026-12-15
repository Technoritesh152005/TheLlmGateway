import http from "k6/http"
import {check} from 'k6'
import {authHeaders,config,chatUrl,loadOptions,setUpKey,summaryOutput} from './lib.js';

export const options = loadOptions();

export function setup(){
return setUpKey()
}

// One request. k6 calls this at the configured rate (see lib.js).
export function run(data) {
  const body = JSON.stringify({
    model: config.model,
    messages: [{ role: 'user', content: 'Say hello' }],
  });
  // The "name" tag groups all requests under one label in the results.
  const response = http.post(chatUrl(), body, { headers: authHeaders(data.key), tags: { name: 'chat' } });
  check(response, {
    'status is 200': (r) => r.status === 200,
    'has an answer': (r) => typeof r.body === 'string' && r.body.indexOf('Hello') !== -1,
  });
}

export function handleSummary(data) {
  return summaryOutput('chat', data);
}