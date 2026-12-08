"""
Summarization service — Real Gemini API implementation.

Uses Google's Gemini 3.5 Flash Lite model (models/gemini-3.5-flash-lite) to generate a clinical
plain-language summary of a patient's medical records.

API Key is read from the GEMINI_API_KEY environment variable (never hardcoded).

GRACEFUL DEGRADATION:
  - If GEMINI_API_KEY is not set → falls back to structured rule-based summary
  - If Gemini call fails (network/quota) → falls back to rule-based summary
  - In both fallback cases, ai_powered=False is returned to the caller

HOW TO SET THE KEY:
  Windows:  $env:GEMINI_API_KEY = "your-key-here"
  Linux:    export GEMINI_API_KEY=your-key-here
  .env file: GEMINI_API_KEY=your-key-here
"""

import os
import logging
from typing import List, Dict, Any
from collections import Counter

logger = logging.getLogger(__name__)

# ─── Gemini SDK Setup (new google-genai package) ────────────────────────────
try:
    from google import genai
    from google.genai import types as genai_types
    _GEMINI_AVAILABLE = True
except ImportError:
    _GEMINI_AVAILABLE = False
    logger.warning("google-genai not installed. Using fallback summarization.")


def _build_records_text(records: List[Dict[str, Any]]) -> str:
    """
    Convert the list of record dicts (from Spring Boot) into a structured
    plain-text block suitable for inclusion in a Gemini prompt.
    """
    lines = []
    for i, r in enumerate(records, 1):
        title = r.get("title", "Untitled")
        category = r.get("category", "UNKNOWN").replace("_", " ").title()
        date = str(r.get("uploadTimestamp", "Unknown date"))[:10]
        content = r.get("content", "") or ""
        # Truncate very long content to avoid exceeding token limits
        if len(content) > 800:
            content = content[:800] + "… [truncated]"
        lines.append(
            f"[Record {i}]\n"
            f"  Title: {title}\n"
            f"  Category: {category}\n"
            f"  Date: {date}\n"
            f"  Content: {content if content.strip() else '(no content text)'}\n"
        )
    return "\n".join(lines)


def _fallback_summary(records: List[Dict[str, Any]]) -> str:
    """
    Rule-based fallback — used when the Gemini API key is absent or the call fails.
    Returns a structured but non-AI-generated summary.
    Uses ASCII-safe characters to avoid Windows cp1252 encoding errors in console logging.
    """
    if not records:
        return "No medical records found for this patient."

    categories = Counter(r.get("category", "UNKNOWN") for r in records)
    sorted_records = sorted(records, key=lambda r: r.get("uploadTimestamp", ""), reverse=True)
    most_recent = sorted_records[0] if sorted_records else None

    lines = [
        "[SUMMARY] MEDICAL HISTORY SUMMARY (Rule-based -- AI service unavailable)",
        "-" * 55,
        f"Total records: {len(records)}",
        "",
        "[BREAKDOWN] Records by category:",
    ]
    for cat, count in categories.most_common():
        lines.append(f"  - {cat.replace('_', ' ').title()}: {count} record(s)")

    if most_recent:
        lines += [
            "",
            "[RECENT] Most recent record:",
            f"  Title: {most_recent.get('title', 'N/A')}",
            f"  Category: {most_recent.get('category', 'N/A').replace('_', ' ').title()}",
            f"  Date: {str(most_recent.get('uploadTimestamp', 'N/A'))[:10]}",
        ]

    lines += [
        "",
        "-" * 55,
        "[INFO] Set GEMINI_API_KEY environment variable to enable AI-powered summarization.",
    ]
    return "\n".join(lines)


def summarize_records(records: List[Dict[str, Any]]) -> tuple[str, bool]:
    """
    Generate a plain-language clinical summary of a patient's medical records.

    Returns:
        (summary_text: str, ai_powered: bool)
        ai_powered=True only when a real Gemini response was received.
    """
    if not records:
        return "No medical records found for this patient.", False

    # ── Try Gemini ────────────────────────────────────────────────────────────
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()

    if not api_key:
        logger.info("GEMINI_API_KEY not set. Using fallback summarization.")
        return _fallback_summary(records), False

    if not _GEMINI_AVAILABLE:
        logger.warning("google-genai not installed. Using fallback.")
        return _fallback_summary(records), False

    try:
        client = genai.Client(api_key=api_key)

        records_text = _build_records_text(records)

        prompt = f"""You are a clinical AI assistant for MediVault, a secure medical records system.
A doctor is reviewing a patient's medical history. Provide a concise, structured, plain-language
summary of the following medical records.

Include the following sections (only if the information is present in the records):
  1. **Record Overview** — Total records, categories present, and date range covered
  2. **Key Findings & Diagnoses** — Notable diagnoses, treatments, and lab results
  3. **Allergies** — Any allergies mentioned in the records
  4. **Current Medications** — Any medications or prescriptions found
  5. **Relevant Medical History** — Important past procedures, conditions, or patterns
  6. **Most Recent Entry** — Date and summary of the latest record
  7. **Important Notes** — Any concerns, follow-ups, or patterns across categories

CRITICAL RULES:
- Be factual and professional. Only summarize information that is explicitly present in the records.
- Do NOT invent, assume, or fabricate any patient information that is not in the records.
- If a section has no relevant data in the records, write "Not found in available records" for that section.
- This summary is for informational reference only — it is NOT a medical diagnosis or treatment recommendation.

Output in clean bullet-point format with clear section headers.
Limit response to ~350 words.

PATIENT RECORDS:
{records_text}

SUMMARY:"""

        response = client.models.generate_content(
            model="models/gemini-3.5-flash-lite",
            contents=prompt,
            config=genai_types.GenerateContentConfig(
                max_output_tokens=700,
                temperature=0.3,
            ),
        )

        summary = response.text.strip()
        # Append medical disclaimer — AI summaries must never be presented as diagnoses
        summary += (
            "\n\n---\n"
            "[DISCLAIMER] This AI-generated summary is for INFORMATIONAL PURPOSES ONLY. "
            "It does NOT constitute a medical diagnosis, clinical recommendation, or treatment advice. "
            "Information is derived solely from the records provided and may be incomplete. "
            "Always rely on professional clinical judgment for medical decisions."
        )
        logger.info("Gemini summarization successful (%d chars)", len(summary))
        return summary, True

    except Exception as e:
        error_msg = str(e).lower()
        if "quota" in error_msg or "429" in error_msg or "resource_exhausted" in error_msg:
            logger.warning("Gemini API quota exhausted: %s. Using fallback.", str(e))
        elif "api_key" in error_msg or "401" in error_msg or "403" in error_msg:
            logger.error("Gemini API key invalid or unauthorized: %s. Using fallback.", str(e))
        else:
            logger.error("Gemini API call failed: %s. Using fallback.", str(e))
        return _fallback_summary(records), False
