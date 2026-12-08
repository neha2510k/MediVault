"""
Summarization route — POST /summarize

Calls the real Gemini summarization service.
Returns ai_powered=True when Gemini responded, False on fallback.
"""

from fastapi import APIRouter
from pydantic import BaseModel
from typing import List, Dict, Any
from services.summarization_service import summarize_records

router = APIRouter()


class SummarizeRequest(BaseModel):
    """Request body for the summarization endpoint."""
    records: List[Dict[str, Any]]  # List of decrypted medical records from Spring Boot


class SummarizeResponse(BaseModel):
    """Response from the summarization endpoint."""
    summary: str
    record_count: int
    ai_powered: bool = False  # True when Gemini responded successfully


@router.post("/summarize", response_model=SummarizeResponse)
async def summarize_records_endpoint(request: SummarizeRequest) -> SummarizeResponse:
    """
    POST /summarize
    Generate a plain-language clinical summary of a patient's medical records.

    Called by Spring Boot's AiIntegrationService.java.
    Input:  { records: [...] }  — list of decrypted record dicts
    Output: { summary: "...", record_count: N, ai_powered: true/false }
    """
    summary, ai_powered = summarize_records(request.records)

    return SummarizeResponse(
        summary=summary,
        record_count=len(request.records),
        ai_powered=ai_powered,
    )
