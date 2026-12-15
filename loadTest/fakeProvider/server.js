const http = require('node:http');

const PORT = Number(process.env.PORT || 9000)
const LATENCY_MS = Number(process.env.LATENCY_MS||20)
const STREAM_CHUNKS = Number(process.env.STREAM_CHUNKS||200)
const CHUNK_INTERVAL_MS = Number(process.env.CHUNK_INTERVAL_MS||20)
const EXPECTED_KEY = process.env.EXPECTED_KEY || "";

const stats = {
    request:0,
    streams:0,
    activeStreams:0,
    cancelledStreams:0
}
//adds sleep for 200 ms
const sleep = (ms)=> new Promise((resolve)=> setTimeout(resolve,ms));

// +/- 10% random variation, so the fake does not answer in perfect lockstep.
const withJitter = (ms) => Math.round(ms * (0.9 + Math.random() * 0.2));

function readBody(req){
return new Promise(

(resolve,reject)=>{
    const parts = []
    req.on('data', (part)=>parts.push(part))
    req.on('end', ()=>resolve(Buffer.concat(parts).toString('utf8')))
    req.on('error',reject);

})}

function sendJson(res, status, object) {
  const body = JSON.stringify(object);
  res.writeHead(status, {
    'Content-Type': 'application/json',
    'Content-Length': Buffer.byteLength(body),
  });
  res.end(body);
}
// Rough token estimate (4 characters ~ 1 token). Good enough for a fake.
function estimateTokens(text) {
  return Math.max(1, Math.ceil(text.length / 4));
}

function chunkObject(id, model, delta, finishReason) {
  return {
    id,
    object: 'chat.completion.chunk',
    created: Math.floor(Date.now() / 1000),
    model,
    choices: [{ index: 0, delta, finish_reason: finishReason }],
  };
}

async function handleChat(req,res){

stats.request = stats.request+1;

if(EXPECTED_KEY && req.headers.authorization != `Bearer ${EXPECTED_KEY}`){
return sendJson(res,401,{message:'Incorrect api key provided'})
}
let request;
try{
request = JSON.parse(await readBody(req))
}catch(error){
 return sendJson(res, 400, { error: { message: 'Request body is not valid JSON.' } });
}

  const model = request.model || 'fake-model';
  const promptText = (request.messages || []).map((m) => String(m.content || '')).join(' ');
  const promptTokens = estimateTokens(promptText);
  const id = `chatcmpl-fake-${Date.now().toString(36)}${Math.random().toString(36).slice(2, 8)}`;

  await sleep(withJitter(LATENCY_MS))

  if(request.stream == true){
  return streamAnswer(req,res,{id,model,promptTokens,includedUsage: !!(request.stream_options || {}).included_usage})
  }

  const content = 'Hello from the fake provider.';
    const completionTokens = estimateTokens(content);
    return sendJson(res, 200, {
      id,
      object: 'chat.completion',
      created: Math.floor(Date.now() / 1000),
      model,
      choices: [{ index: 0, message: { role: 'assistant', content }, finish_reason: 'stop' }],
      usage: {
        prompt_tokens: promptTokens,
        completion_tokens: completionTokens,
        total_tokens: promptTokens + completionTokens,
      },
    });
}

// Streams the answer as Server-Sent Events, one small piece at a time.
async function streamAnswer(req, res, { id, model, promptTokens, includeUsage }) {
  stats.streams += 1;
  stats.activeStreams += 1;

  // If the caller hangs up, stop writing. (This is how we can see the gateway cancelling us.)
  let closed = false;
  res.on('close', () => {
    if (!closed) {
      closed = true;
      stats.cancelledStreams += 1;
    }
  });

  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
  });

  const write = (object) => res.write(`data: ${JSON.stringify(object)}\n\n`);

  write(chunkObject(id, model, { role: 'assistant', content: '' }, null));
  for (let i = 0; i < STREAM_CHUNKS && !closed; i += 1) {
    write(chunkObject(id, model, { content: `word${i} ` }, null));
    await sleep(withJitter(CHUNK_INTERVAL_MS));
  }

  if (!closed) {
    write(chunkObject(id, model, {}, 'stop'));
    if (includeUsage) {
      // Same shape OpenAI uses: a last chunk with no choices and the token counts.
      write({
        id,
        object: 'chat.completion.chunk',
        created: Math.floor(Date.now() / 1000),
        model,
        choices: [],
        usage: {
          prompt_tokens: promptTokens,
          completion_tokens: STREAM_CHUNKS,
          total_tokens: promptTokens + STREAM_CHUNKS,
        },
      });
    }
    res.write('data: [DONE]\n\n');
    closed = true; // finished normally: do not count this as a cancellation
    res.end();
  }
  stats.activeStreams -= 1;
}


const server = http.createServer((req, res) => {
  const path = (req.url || '').split('?')[0];

  if (req.method === 'POST' && path === '/v1/chat/completions') {
    handleChat(req, res).catch((error) => {
      console.error('fake provider error:', error);
      if (!res.headersSent) sendJson(res, 500, { error: { message: 'fake provider crashed' } });
    });
  } else if (req.method === 'GET' && path === '/stats') {
    sendJson(res, 200, stats);
  } else if (req.method === 'GET' && path === '/healthz') {
    res.writeHead(200, { 'Content-Type': 'text/plain' });
    res.end('ok');
  } else {
    sendJson(res, 404, { error: { message: 'not found' } });
  }
});

server.keepAliveTimeout = 65_000;
server.headersTimeout = 66_000;

server.listen(PORT, () => {
  console.log(
    `Fake OpenAI-compatible provider running on http://localhost:${PORT}/v1/chat/completions ` +
      `(latency ${LATENCY_MS} ms, stream ${STREAM_CHUNKS} chunks every ${CHUNK_INTERVAL_MS} ms)`
  );
});
