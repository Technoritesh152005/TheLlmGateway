import http from 'k6/http'
export const config = {
    target:__ENV.TARGET || 'gateway'
      gatewayUrl: __ENV.GATEWAY_URL || 'http://localhost:8080',
      providerUrl: __ENV.PROVIDER_URL || 'http://localhost:9000',
      model: __ENV.MODEL || 'gpt-fake',
      rate: Number(__ENV.RATE || 100), // requests per second during the measured phase
        duration: __ENV.DURATION || '60s', // length of the measured phase
        warmup: __ENV.WARMUP || '15s', // warm-up phase before measuring (not reported)
        apiKey: __ENV.API_KEY || '', // an existing gateway key (otherwise one is created)
        adminToken: __ENV.ADMIN_TOKEN || '', // used to create a test key when API_KEY is not given
        maxVUs: Number(__ENV.MAX_VUS || 1000),
}

export function loadOption(){

    const scenario = (phase, rate, duration, startTime, preAllocatedVUs)=> ({
    //instead of suppose it becomes overload it doesnt wqait for prev virtual user to finsih its task. it maintains throughput nd make new users
    executor:'constant-arrival-rate',
    rate,
    timeUnit:'1s',
    duration,
    startTime,
    preAllocatedVUs,
    maxVUs:config.maxVUs,
    exec:'run',
    tags:{phase}

    })

     return {
        scenarios: {
          warmup: scenario('warmup', Math.max(1, Math.round(config.rate / 4)), config.warmup, '0s', 20),
          measured: scenario('measured', config.rate, config.duration, confg.warmup, 50),
        },
        //it checks after test is runned with condiiton
        thresholds: {
              // The real pass/fail rule: fewer than 1% failed requests.
              'http_req_failed{phase:measured}': ['rate<0.01'],
              // The rules below are deliberately very loose. Their purpose is to make k6 record separate
              // numbers for the measured phase, which our summary reads.
              'http_req_duration{phase:measured}': ['p(99)<600000'],
              'http_req_waiting{phase:measured}': ['p(99)<600000'],
              'http_reqs{phase:measured}': ['count>=0'],
            },
            summaryTrendStats:[
            'avg','min','med','p(90)','p(95)', 'p(99)', 'max'
            ],
}

export function chatUrl (){
const baseUrl = confg.target ==='direct'? config.provideUrl:config.gatewayUrl
return `${base}/v1/chat/completions`;
}

export function authHeaders(key) {
  return { 'Content-Type': 'application/json', Authorization: `Bearer ${key}` };
}

//runs before running the test
export function setupKey(){

 if(config.target ==='direct'){
 return {key:config.apiKey|| 'fake-key'}
 }

 if(config.apiKey){
 return {key:config.apiKey}
 }

}

export function summaryOutput(name, data) {
  const summary = formatSummary(name, config, data);
  return {
    stdout: `${summary.text}\n`,
    [resultFileName(name, config)]: JSON.stringify(summary.json, null, 2),
  };
}


