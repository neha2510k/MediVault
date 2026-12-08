"""
PDF text-extraction route — POST /extract-pdf-text

Called by the Spring Boot backend (AiIntegrationService) when a doctor
requests PDF-based summarization.

The endpoint receives the absolute filesystem path of an uploaded PDF
(already validated to be within the server's upload directory),
extracts selectable text with pypdf, then optionally passes that text
to the Gemini summarization pipeline.

SECURITY NOTES:
  - The path is NEVER returned to the caller.
  - Only files inside the configured upload directory are served.
  - This endpoint is never called by the browser directly — it is an
    internal Spring Boot → Python call, both on localhost.
"""

import os
import logging
from fastapi import APIRouter, HTTPException
from pydantic import BaseModel

logger = logging.getLogger(__name__)

router = APIRouter()

# Allowed upload directory prefix — refuse any path outside this root
# Defaults to ./uploads (matches Spring Boot's file.upload.dir)
UPLOAD_DIR = os.environ.get("UPLOAD_DIR", "./uploads")


class PdfExtractRequest(BaseModel):
    """Request body: absolute path to the PDF on the server filesystem."""
    file_path: str   # absolute path, set by Spring Boot
    record_id: int   # for logging only


class PdfExtractResponse(BaseModel):
    """Response: extracted text and page count."""
    text: str
    page_count: int
    extraction_method: str   # "text" | "empty" | "error"
    message: str = ""


@router.post("/extract-pdf-text", response_model=PdfExtractResponse)
async def extract_pdf_text(request: PdfExtractRequest) -> PdfExtractResponse:
    """
    POST /extract-pdf-text
    Extract selectable text from an uploaded PDF file.

    Input:  { file_path: "/absolute/path/to/file.pdf", record_id: 42 }
    Output: { text: "...", page_count: N, extraction_method: "text"|"empty"|"error" }
    """
    file_path = request.file_path
    record_id = request.record_id

    # ── Validate path is within uploads directory ──────────────────────────
    # Resolve both paths to avoid symlink / traversal tricks
    try:
        abs_upload = os.path.realpath(os.path.abspath(UPLOAD_DIR))
        abs_file   = os.path.realpath(os.path.abspath(file_path))
        if not abs_file.startswith(abs_upload):
            logger.warning(
                "SECURITY: Rejected path outside upload dir: record_id=%d", record_id)
            raise HTTPException(status_code=403, detail="File path not permitted")
    except Exception as e:
        if isinstance(e, HTTPException):
            raise
        raise HTTPException(status_code=400, detail=f"Invalid file path: {e}")

    if not os.path.exists(abs_file):
        raise HTTPException(status_code=404, detail="File not found on server")

    # Only allow PDF files in this endpoint
    if not abs_file.lower().endswith(".pdf"):
        return PdfExtractResponse(
            text="",
            page_count=0,
            extraction_method="error",
            message="File is not a PDF — text extraction not applicable."
        )

    # ── Extract text with pypdf ────────────────────────────────────────────
    try:
        import pypdf

        extracted_pages = []
        with open(abs_file, "rb") as f:
            reader = pypdf.PdfReader(f)
            page_count = len(reader.pages)
            for page in reader.pages:
                page_text = page.extract_text() or ""
                if page_text.strip():
                    extracted_pages.append(page_text)

        full_text = "\n\n".join(extracted_pages).strip()

        if full_text:
            logger.info(
                "PDF text extraction successful: record_id=%d pages=%d chars=%d",
                record_id, page_count, len(full_text)
            )
            # Truncate to 12 000 chars to stay within Gemini token limits
            if len(full_text) > 12000:
                full_text = full_text[:12000] + "\n\n[... document truncated for length ...]"

            return PdfExtractResponse(
                text=full_text,
                page_count=page_count,
                extraction_method="text",
                message=f"Extracted text from {page_count} page(s)."
            )
        else:
            # Scanned / image-based PDF — no selectable text
            logger.info(
                "PDF appears to be image-based (no selectable text): record_id=%d pages=%d",
                record_id, page_count
            )
            return PdfExtractResponse(
                text="",
                page_count=page_count,
                extraction_method="empty",
                message=(
                    "This PDF appears to be image-based or scanned. "
                    "No selectable text could be extracted. "
                    "OCR is not currently supported."
                )
            )

    except ImportError:
        logger.error("pypdf is not installed — cannot extract PDF text")
        return PdfExtractResponse(
            text="",
            page_count=0,
            extraction_method="error",
            message="PDF extraction library not installed on the server."
        )
    except Exception as e:
        logger.error("PDF extraction failed for record_id=%d: %s", record_id, str(e))
        return PdfExtractResponse(
            text="",
            page_count=0,
            extraction_method="error",
            message=f"Could not read PDF: {e}"
        )

