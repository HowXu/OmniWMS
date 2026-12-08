"""Two model calls: choose fixed reads for one authorized order, then explain their results."""
import json
import os
from datetime import UTC, datetime
from pathlib import Path

import httpx2
from fastapi import HTTPException

from app.util.tools import ReadTools

DESCRIPTIONS = {
    'get_order': '查询当前订单的权威状态。只问状态时只选此工具。',
    'get_reservation': '查询同一订单的预占号、状态和到期时间。排查过期时使用。',
    'search_events': '查询同一订单的事件编号、类型和时间，用于追查原因或时间线。',
}
TOOLS = [{'type': 'function', 'function': {'name': name, 'description': desc,
          'parameters': {'type': 'object', 'properties': {}, 'additionalProperties': False}}}
         for name, desc in DESCRIPTIONS.items()]
PROMPT = ('你是仓库只读查证助手。工具已绑定到当前订单，无需参数。先选必要的工具，'
          '询问原因时查对应预占和事件，再用简短中文回答并引用实际记录号。'
          '订单和预占是业务快照；事件来自异步索引。事件 null 为服务不可用，[] 为未命中，'
          '两者都不能证明业务未发生。不能推断员工责任或编造原因。不执行操作。')


def chat(client, messages, *, select=False):
    body = {'model': os.getenv('DEEPSEEK_MODEL', 'deepseek-flash'), 'messages': messages,
            'max_tokens': 500, 'thinking': {'type': 'disabled'}}
    if select:
        body.update(tools=TOOLS, tool_choice='required')
    try:
        r = client.post('https://api.deepseek.com/chat/completions', json=body)
        r.raise_for_status()
        msg = r.json()['choices'][0]['message']
        if not isinstance(msg, dict):
            raise ValueError
        return msg
    except httpx2.HTTPError:
        raise HTTPException(503, 'DeepSeek 暂不可用，可使用普通订单查证') from None
    except (KeyError, IndexError, TypeError, ValueError):
        raise HTTPException(502, '模型返回的消息格式无效') from None


def evidence_for(name, tools, oid, order):
    if name == 'get_order':
        return order
    try:
        if name == 'get_reservation':
            r = tools.get_reservation(oid)
            return {k: r[k] for k in ('id', 'status', 'expiresAt')}
        events = tools.search_events(oid)['events']
        return [{k: e[k] for k in ('eventId', 'eventType', 'occurredAt')} for e in events]
    except httpx2.HTTPStatusError as e:
        if name == 'get_reservation' and e.response.status_code == 404:
            return None
        if name == 'search_events' and e.response.status_code >= 500:
            return None
        raise
    except httpx2.RequestError:
        if name == 'search_events':
            return None
        raise


def diagnose_order(tools: ReadTools, oid: int, question: str):
    row = tools.get_order(oid)  # Fail closed before sending even the question to the provider.
    order = {k: row[k] for k in ('id', 'status')}
    try:
        key = Path(os.getenv('DEEPSEEK_KEY_FILE', '/run/secrets/deepseek_key')).read_text().strip()
    except OSError:
        key = ''
    if not key:
        raise HTTPException(503, '未配置 DeepSeek，可使用普通订单查证')
    messages: list[dict[str, str | list[dict[str, object]] | None]] = [
        {'role': 'system', 'content': PROMPT}, {'role': 'user', 'content': question},
    ]
    with httpx2.Client(headers={'Authorization': 'Bearer ' + key}, trust_env=False,
                       timeout=httpx2.Timeout(25, connect=5)) as client:
        msg = chat(client, messages, select=True)
        calls = msg.get('tool_calls')
        if not isinstance(calls, list) or not 1 <= len(calls) <= len(TOOLS):
            raise HTTPException(502, '模型没有选择有效的只读工具')
        messages.append({'role': 'assistant', 'content': None, 'tool_calls': calls})
        evidence = {}
        for call in calls:
            try:
                fn = call['function']; name = fn['name']; call_id = call['id']
                if (call['type'] != 'function' or not isinstance(call_id, str) or not call_id
                        or name not in DESCRIPTIONS or name in evidence or json.loads(fn['arguments']) != {}):
                    raise ValueError
            except (KeyError, TypeError, ValueError):
                raise HTTPException(502, '模型工具名或参数不在许可范围内') from None
            evidence[name] = evidence_for(name, tools, oid, order)
            messages.append({'role': 'tool', 'tool_call_id': call_id,
                             'content': json.dumps(evidence[name], ensure_ascii=False)})
        observed = datetime.now(UTC)
        answer = chat(client, messages).get('content')
        if not isinstance(answer, str) or not answer.strip():
            raise HTTPException(502, '模型未返回回答')
    return {'orderId': oid, 'orderStatus': order['status'], 'answer': answer.strip(),
            'toolsUsed': list(evidence), 'evidence': evidence, 'observedAt': observed}
