"""
Anomaly detection route — POST /anomaly-detect
Also exposes GET /anomaly-detect/model-info for precision/recall metrics.
"""

from fastapi import APIRouter
from pydantic import BaseModel
from typing import List, Dict, Any, Optional
from services.anomaly_service import detect_anomalies, get_model_metrics

router = APIRouter()


class AnomalyDetectRequest(BaseModel):
    """Request body for anomaly detection."""
    audit_events: List[Dict[str, Any]]  # Recent audit log entries from Spring Boot


class AnomalyDetectResponse(BaseModel):
    """Response from anomaly detection."""
    anomalies_detected: bool
    flags: List[Dict[str, Any]]
    risk_score: int         # 0–100
    events_analyzed: int
    details: str
    actors_analyzed: Optional[int] = None
    model_info: Optional[Dict[str, Any]] = None
    note: Optional[str] = None


@router.post("/anomaly-detect", response_model=AnomalyDetectResponse)
async def anomaly_detect(request: AnomalyDetectRequest) -> AnomalyDetectResponse:
    """
    POST /anomaly-detect
    Analyze audit log events for suspicious access patterns using Isolation Forest.

    Called by Spring Boot's AiIntegrationService.java.
    Input:  { audit_events: [...] }
    Output: { anomalies_detected: bool, flags: [...], risk_score: N, model_info: {...} }
    """
    result = detect_anomalies(request.audit_events)

    return AnomalyDetectResponse(
        anomalies_detected=result["anomalies_detected"],
        flags=result["flags"],
        risk_score=result["risk_score"],
        events_analyzed=result.get("events_analyzed", len(request.audit_events)),
        actors_analyzed=result.get("actors_analyzed"),
        details=result["details"],
        model_info=result.get("model_info"),
        note=result.get("note"),
    )


@router.get("/anomaly-detect/model-info")
async def model_info() -> Dict[str, Any]:
    """
    GET /anomaly-detect/model-info
    Return the trained model's precision, recall, F1, and configuration.
    Used by the admin UI to display model metrics.
    """
    return get_model_metrics()
