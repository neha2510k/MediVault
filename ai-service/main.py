"""
MediVault AI Service — Python FastAPI Microservice
====================================================
Provides two AI endpoints called by the Spring Boot backend:
  POST /summarize       → Plain-language medical record summary
  POST /anomaly-detect  → Flag suspicious access patterns

ARCHITECTURE NOTE:
This service is called by Spring Boot via REST (AiIntegrationService.java).
Spring Boot → HTTP POST → Python FastAPI → Response JSON → Spring Boot → React UI

DESIGN PATTERN (Swap-in Ready):
The summarization and anomaly functions currently use mock/statistical logic.
They are structured so a real LLM API call can be added later:
  - Replace summarization_service.mock_summarize() with an OpenAI/Gemini API call
  - Replace anomaly_service.detect_anomalies() with an ML model prediction
  No structural changes needed.

HOW TO RUN:
  pip install -r requirements.txt
  uvicorn main:app --host 0.0.0.0 --port 8000 --reload
"""

import os
from dotenv import load_dotenv

# Load .env BEFORE anything reads environment variables (e.g., GEMINI_API_KEY)
load_dotenv()

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from routes.summarize import router as summarize_router
from routes.anomaly import router as anomaly_router
from routes.pdf_extract import router as pdf_extract_router

# ─── App Initialization ───────────────────────────────────────────────────
app = FastAPI(
    title="MediVault AI Service",
    description="AI-powered medical record summarization and anomaly detection",
    version="1.0.0"
)

# ─── CORS Configuration ───────────────────────────────────────────────────
# Allow requests from Spring Boot backend (localhost:8080)
# In production: restrict to your actual backend domain
app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:8080", "http://localhost:5173"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# ─── Register Routers ────────────────────────────────────────────────────
app.include_router(summarize_router, prefix="", tags=["Summarization"])
app.include_router(anomaly_router, prefix="", tags=["Anomaly Detection"])
app.include_router(pdf_extract_router, prefix="", tags=["PDF Extraction"])


@app.get("/")
def health():
    """Health check endpoint."""
    return {
        "status": "UP",
        "service": "MediVault AI Service",
        "version": "1.0.0",
        "endpoints": ["/summarize", "/anomaly-detect"]
    }


if __name__ == "__main__":
    import uvicorn
    uvicorn.run("main:app", host="0.0.0.0", port=8000, reload=True)
