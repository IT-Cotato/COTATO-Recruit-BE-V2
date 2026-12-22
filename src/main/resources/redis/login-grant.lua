-- KEYS[1] = 로그인 하나. ARGV = 작업, 회원 ID, 유휴 ms, 절대 만료 ms,
-- 새 세대, 새 해시, 기대하는 이전 세대, 이전 해시. BIGINT와 세대는 문자열로 비교한다.
local key, op, member = KEYS[1], ARGV[1], ARGV[2]
local exists = redis.call('EXISTS', key) == 1

if op == 'CREATE' then
    if exists then return 'CONFLICT' end
elseif not exists then
    if op == 'REVOKE' then return 'OK' end
    return 'INACTIVE'
end

local absolute = ARGV[4]
if exists then
    local state = redis.call('HMGET', key, 'memberId', 'generation', 'refreshTokenHash', 'absoluteExpiresAt')
    if state[1] ~= member then return 'INACTIVE' end
    if op == 'REVOKE' then
        redis.call('DEL', key)
        return 'OK'
    end
    if not state[2] or not state[3] or not state[4] or redis.call('PTTL', key) < 0 then
        return 'CORRUPT'
    end
    absolute = state[4]
    if op == 'ROTATE' then
        if state[2] ~= ARGV[7] or state[3] ~= ARGV[8] then
            redis.call('DEL', key)
            return 'REUSED'
        end
        if absolute ~= ARGV[4] then return 'CORRUPT' end
    elseif op ~= 'TOUCH' then
        return 'INVALID'
    end
end

-- 유휴 기한은 Redis 시계로 계산한다. 최초 Refresh의 exp는 연장하지 않는다.
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local deadline = math.min(now + tonumber(ARGV[3]), tonumber(absolute))
if deadline <= now then
    redis.call('DEL', key)
    return 'INACTIVE'
end
if op == 'CREATE' then
    redis.call('HSET', key, 'memberId', member, 'generation', ARGV[5],
            'refreshTokenHash', ARGV[6], 'absoluteExpiresAt', absolute)
elseif op == 'ROTATE' then
    redis.call('HSET', key, 'generation', ARGV[5], 'refreshTokenHash', ARGV[6])
end
redis.call('PEXPIREAT', key, deadline)
return 'OK'
