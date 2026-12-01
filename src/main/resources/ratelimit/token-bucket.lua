
//gets all the argument from args
local keyCapacity    = tonumber(ARGV[1])
local keyRate        = tonumber(ARGV[2])
local tenantCapacity = tonumber(ARGV[3])
local tenantRate     = tonumber(ARGV[4])
local cost           = tonumber(ARGV[5])
local quotaLimit     = tonumber(ARGV[6])
local quotaResetSec  = tonumber(ARGV[7])

local EPSILON = 0.000000001

//we give or use redis clock ause diff instance time could be diff and refil time would cause insconsistency of refilling balance
local time = redis.call('TIME')
local nowMs = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)

//finds how many time to refil
local function msFor(missing, ratePerSec)
  if missing <= 0 then
    return 0
  end
  return math.ceil(missing / ratePerSec * 1000)
end

//calculate current tokens as per after refiling
local function currentTokens(key, capacity, ratePerSec)
  local state = redis.call('HMGET', key, 'tokens', 'ts')
  local tokens = tonumber(state[1])
  local updatedAt = tonumber(state[2])
  if tokens == nil or updatedAt == nil then
    return capacity -- a bucket we have never seen starts full
  end
  local elapsedMs = nowMs - updatedAt
  if elapsedMs < 0 then
    elapsedMs = 0 -- the clock went backwards: add nothing rather than remove tokens
  end
  local refilled = tokens + elapsedMs * ratePerSec / 1000
  if refilled > capacity then
    refilled = capacity
  end
  return refilled
end


//now check daily quota limit
-- 1) Daily quota first: it is the cheapest check and also the hardest limit.
if quotaLimit > 0 then
  local used = tonumber(redis.call('GET', KEYS[3])) or 0
  if used + cost > quotaLimit then
    local waitMs = quotaResetSec * 1000
    return { 0, 3, quotaLimit, 0, waitMs, waitMs }
  end
end

-- 2) The two buckets. Both are read BEFORE anything is changed, so a rejection costs nothing.
local keyTokens = currentTokens(KEYS[1], keyCapacity, keyRate)
local tenantTokens = currentTokens(KEYS[2], tenantCapacity, tenantRate)

if keyTokens < cost - EPSILON then
  return { 0, 1, keyCapacity, math.floor(keyTokens), msFor(cost - keyTokens, keyRate),
           msFor(keyCapacity - keyTokens, keyRate) }
end
if tenantTokens < cost - EPSILON then
  return { 0, 2, tenantCapacity, math.floor(tenantTokens), msFor(cost - tenantTokens, tenantRate),
           msFor(tenantCapacity - tenantTokens, tenantRate) }
end

-- 3) Allowed: spend the tokens, write the state back and set an expiry. Once a bucket would be
-- completely full again it is identical to a new one, so it may expire (idle buckets clean up).
keyTokens = keyTokens - cost
tenantTokens = tenantTokens - cost
if keyTokens < 0 then keyTokens = 0 end
if tenantTokens < 0 then tenantTokens = 0 end

redis.call('HSET', KEYS[1], 'tokens', keyTokens, 'ts', nowMs)
redis.call('PEXPIRE', KEYS[1], msFor(keyCapacity, keyRate) + 1000)
redis.call('HSET', KEYS[2], 'tokens', tenantTokens, 'ts', nowMs)
redis.call('PEXPIRE', KEYS[2], msFor(tenantCapacity, tenantRate) + 1000)

if quotaLimit > 0 then
  redis.call('INCRBY', KEYS[3], cost)
  if redis.call('TTL', KEYS[3]) < 0 then
    -- first use today: the counter lives a bit longer than the day, then disappears by itself
    redis.call('EXPIRE', KEYS[3], quotaResetSec + 3600)
  end
end