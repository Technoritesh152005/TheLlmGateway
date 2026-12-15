// Pure helper functions for the load-test summary. They import nothing from k6, so they can be
// tested with plain Node. k6 passes a "data" object at the end of a run; we turn it into a short
// readable text plus a JSON file with the numbers to keep.

// "60s" -> 60, "2m" -> 120, "1h" -> 3600. Used to compute the real requests per second.
export function toSeconds(text) {
  const match = /^(\d+(?:\.\d+)?)(s|m|h)$/.exec(String(text).trim());
  if (!match) {
    throw new Error(`Unsupported duration "${text}". Use something like 30s, 2m or 1h.`);
  }
  const unit = { s: 1, m: 60, h: 3600 }[match[2]];
  return Number(match[1]) * unit;
}

// Reads one value of one metric, or undefined when the metric does not exist.
function value(data, metric, stat) {
  const entry = data.metrics && data.metrics[metric];
  return entry && entry.values ? entry.values[stat] : undefined;
}

const round = (number) => (typeof number === 'number' ? Math.round(number * 100) / 100 : null);
const pad = (number) => (number === null ? '   n/a' : String(number).padStart(8));

// Builds { text, json } from k6's end-of-test data. Only the "measured" phase is reported
// (the warm-up phase is excluded on purpose: it includes JIT warm-up and cold connections).
export function formatSummary(name, config, data) {
  const duration = 'http_req_duration{phase:measured}'; // total time of a request
  const waiting = 'http_req_waiting{phase:measured}'; // time until the first byte arrived
  const count = value(data, 'http_reqs{phase:measured}', 'count') || 0;
  const seconds = toSeconds(config.duration);
  const failedRate = value(data, 'http_req_failed{phase:measured}', 'rate') || 0;
  const dropped = value(data, 'dropped_iterations', 'count') || 0;

  const stats = (metric) => ({
    avg: round(value(data, metric, 'avg')),
    p50: round(value(data, metric, 'med')),
    p90: round(value(data, metric, 'p(90)')),
    p95: round(value(data, metric, 'p(95)')),
    p99: round(value(data, metric, 'p(99)')),
    max: round(value(data, metric, 'max')),
  });

  const json = {
    test: name,
    target: config.target,
    model: config.model,
    targetRate: config.rate,
    measuredSeconds: seconds,
    requests: count,
    achievedRate: round(count / seconds),
    failedPercent: round(failedRate * 100),
    droppedIterations: dropped,
    latencyMs: stats(duration),
    timeToFirstByteMs: stats(waiting),
  };

  const row = (label, s) =>
    `  ${label.padEnd(24)}${pad(s.avg)}${pad(s.p50)}${pad(s.p90)}${pad(s.p95)}${pad(s.p99)}${pad(s.max)}`;
  const lines = [
    `== ${name} (${config.target}) ==`,
    `load: ${config.rate} req/s for ${config.duration} (after ${config.warmup} warm-up), model ${config.model}`,
    `requests: ${count} (${json.achievedRate} req/s achieved), failed: ${json.failedPercent}%`,
    `  ${''.padEnd(24)}     avg     p50     p90     p95     p99     max   (ms)`,
    row('total time', json.latencyMs),
    row('time to first byte', json.timeToFirstByteMs),
  ];
  if (dropped > 0) {
    lines.push(
      `WARNING: ${dropped} iterations were dropped. The load generator ran out of virtual users ` +
        `(raise MAX_VUS) or the machine is saturated, so these numbers are NOT trustworthy.`
    );
  }
  return { text: lines.join('\n'), json };
}

// "chat" + config -> "loadtest/results/chat-gateway-100rps.json"
export function resultFileName(name, config) {
  return `loadtest/results/${name}-${config.target}-${config.rate}rps.json`;
}
