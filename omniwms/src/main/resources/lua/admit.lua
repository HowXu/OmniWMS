-- KEYS[1]: 仓 库位 SKU的可用量提示 wms:admit:{1:11:21}
-- KEYS[2]: 该维度下的订单标记 wms:admit:{1:11:21}:order:75
-- ARGV[1]: 本单的取量
-- ARGV[2]: MYSQL查到的可用量
if redis.call("EXISTS", KEYS[2]) == 1 then
	return 1
end

if redis.call("EXISTS", KEYS[1]) == 0 then
	if ARGV[2] == "" then
		return -1
	end
	redis.call("SET", KEYS[1], ARGV[2], "EX", 5)
end

if tonumber(redis.call("GET", KEYS[1])) < tonumber(ARGV[1]) then
	return 0
end

redis.call("DECRBY", KEYS[1], ARGV[1])
redis.call("SET", KEYS[2], "1", "EX", 5)
return 1
