from fastapi import FastAPI

from app.agent.assistant import router

app = FastAPI(title="OmniWMS Agent")
app.include_router(router)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "UP"}
