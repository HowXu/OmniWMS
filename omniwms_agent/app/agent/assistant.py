import os
from datetime import UTC, datetime
from typing import Annotated

import httpx2
from fastapi import APIRouter, Depends, HTTPException, Response
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from httpx2 import HTTPStatusError, RequestError
from pydantic import BaseModel, ConfigDict, Field

from app.agent.diagnose import diagnose_order
from app.util.tools import BIGINT, ReadTools

router = APIRouter()
bearer = HTTPBearer()


class Ask(BaseModel):
    model_config = ConfigDict(extra="forbid")
    orderId: int = Field(strict=True, gt=0, le=BIGINT)


def inspect_order(tools: ReadTools, order_id: int) -> dict:
    order = tools.get_order(order_id)

    try:
        r = tools.get_reservation(order_id)
        reservation = {k: r[k] for k in ("id", "status", "expiresAt")}
    except HTTPStatusError as e:
        if e.response.status_code != 404:
            raise
        reservation = None

    try:
        events = tools.search_events(order_id)["events"]
        note = "以下为已检索到的事件:\n" if events else "未检索到事件"
    except (RequestError, HTTPStatusError) as e:
        if isinstance(e, HTTPStatusError) and e.response.status_code < 500:
            raise
        events, note = None, "事件证据暂不可用"
    status = order["status"]
    label = {
        "SHIPPED": "已出库",
        "EXPIRED": "预占已过期",
        "PICKING": "拣货中",
        "RESERVED": "已预占",
        "PENDING": "待确认",
        "INSUFFICIENT": "库存不足",
        "INVALID": "订单无效",
    }.get(status, status)

    return {
        "orderId": order["id"],
        "conclusion": f"订单当前状态: {label}",
        "reservation": reservation,
        "events": events,
        "eventNote": note,
        "observedAt": datetime.now(UTC),
    }


class Diagnose(Ask):
    question: str = Field(min_length=1, max_length=300, pattern=r"\S")


def caller_tools(response: Response, auth: HTTPAuthorizationCredentials = Depends(bearer)):
    response.headers["Cache-Control"] = "no-store"
    with httpx2.Client(
        base_url=os.getenv("WMS_GATEWAY_URL", "http://gateway:8080"),
        headers={"Authorization": f"Bearer {auth.credentials}"},
        timeout=5,
        trust_env=False,
    ) as client:
        try:
            yield ReadTools(client)
        except HTTPStatusError as e:
            code = e.response.status_code
            raise HTTPException(
                code if code in (401, 404, 403) else 503, "无法读取授权的业务记录"
            ) from None
        except RequestError:
            raise HTTPException(503, "业务服务暂不可用") from None


Caller = Annotated[ReadTools, Depends(caller_tools)]


@router.post("/api/assistant/ask")
def ask(body: Ask, tools: Caller):
    return inspect_order(tools, body.orderId)


@router.post("/api/assistant/diagnose")
def diagnose(body: Diagnose, tools: Caller):
    return diagnose_order(tools, body.orderId, body.question)
