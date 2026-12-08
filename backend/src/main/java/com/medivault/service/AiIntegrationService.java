package com.medivault.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AiIntegrationService — HTTP client calling the Python FastAPI AI microservice.
 *
 * Spring Boot → HTTP REST → Python FastAPI (port 8000)
 *
 * GRACEFUL DEGRADATION:
 * If the AI service is unavailable (not running, network error, timeout),
 * each method returns a meaningful fallback response rather than crashing.
 * AI features are supplementary — core medical record functionality works without them.
 *
 * ENDPOINTS CALLED:
 *   POST /summarize          → Gemini-powered medical record summarization
 *   POST /anomaly-detect     → Isolation Forest anomaly detection
 *   GET  /anomaly-detect/model-info → Model precision/recall metrics
 */
@Slf4j
@Service
public class AiIntegrationService {

    @Value("${ai.service.url}")
    private String aiServiceUrl;

    // RestTemplate: synchronous Spring HTTP client (sufficient for low-traffic AI calls)
    // In production: use WebClient (reactive) for higher throughput
    private final RestTemplate restTemplate;

    public AiIntegrationService() {
        // Configure timeouts so Spring Boot doesn't hang if the AI service is unresponsive
        org.springframework.http.client.SimpleClientHttpRequestFactory factory =
            new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);  // 10 seconds to establish connection
        factory.setReadTimeout(60_000);     // 60 seconds to receive response (Gemini can take time)
        this.restTemplate = new RestTemplate(factory);
    }

    // ─── Summarization ────────────────────────────────────────────────────────

    /**
     * Call POST /summarize on the Python AI service.
     *
     * Sends the patient's decrypted records and gets back a plain-language
     * clinical summary (Gemini-powered or rule-based fallback).
     *
     * @param records List of decrypted record maps (from PatientService.decryptRecord)
     * @return Map with keys: summary (String), recordCount (int), aiPowered (bool)
     */
    public Map<String, Object> summarizeRecords(List<Map<String, Object>> records) {
        try {
            String url = aiServiceUrl + "/summarize";

            Map<String, Object> requestBody = Map.of("records", records);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);

            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = (ResponseEntity<Map<String, Object>>)
                (ResponseEntity<?>) restTemplate.exchange(url, HttpMethod.POST, entity, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Map<String, Object> body = response.getBody();
                Map<String, Object> result = new HashMap<>();
                result.put("summary", body.getOrDefault("summary", "No summary available."));
                result.put("recordCount", body.getOrDefault("record_count", records.size()));
                result.put("aiPowered", body.getOrDefault("ai_powered", false));
                return result;
            }
        } catch (RestClientException e) {
            log.warn("AI summarization service unavailable: {}. Using fallback.", e.getMessage());
        }
        return fallbackSummaryMap(records);
    }

    // ─── Anomaly Detection ────────────────────────────────────────────────────

    /**
     * Call POST /anomaly-detect on the Python AI service.
     *
     * Sends recent audit events to the Isolation Forest model.
     *
     * @param auditEvents List of recent audit log entry maps
     * @return Map with keys: anomalies_detected, flags, risk_score, model_info, etc.
     */
    public Map<String, Object> detectAnomalies(List<Map<String, Object>> auditEvents) {
        try {
            String url = aiServiceUrl + "/anomaly-detect";

            Map<String, Object> requestBody = Map.of("audit_events", auditEvents);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);

            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = (ResponseEntity<Map<String, Object>>)
                (ResponseEntity<?>) restTemplate.exchange(url, HttpMethod.POST, entity, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return new HashMap<>(response.getBody());
            }
        } catch (RestClientException e) {
            log.warn("AI anomaly detection service unavailable: {}. Returning fallback.", e.getMessage());
        }

        // Fallback: return a clear "service down" response
        Map<String, Object> fallback = new HashMap<>();
        fallback.put("anomalies_detected", false);
        fallback.put("message", "AI service unavailable — anomaly detection skipped");
        fallback.put("flags", List.of());
        fallback.put("risk_score", 0);
        fallback.put("events_analyzed", auditEvents.size());
        fallback.put("details", "The Python AI microservice is not reachable. " +
            "Start it with: uvicorn main:app --port 8000");
        return fallback;
    }

    /**
     * Call GET /anomaly-detect/model-info to retrieve the trained model's
     * precision, recall, F1 and configuration from the Python service.
     */
    public Map<String, Object> getAnomalyModelInfo() {
        try {
            String url = aiServiceUrl + "/anomaly-detect/model-info";
            HttpHeaders headers = new HttpHeaders();
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = (ResponseEntity<Map<String, Object>>)
                (ResponseEntity<?>) restTemplate.exchange(url, HttpMethod.GET, entity, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return new HashMap<>(response.getBody());
            }
        } catch (RestClientException e) {
            log.warn("Could not fetch anomaly model info: {}", e.getMessage());
        }
        return Map.of(
            "error", "AI service unavailable",
            "algorithm", "Isolation Forest (scikit-learn)",
            "note", "Start the Python AI service to view model metrics"
        );
    }

    // ─── PDF Summarization ────────────────────────────────────────────────────

    /**
     * Extract text from a PDF file (via Python /extract-pdf-text),
     * then generate a Gemini-powered summary of that text.
     *
     * Flow:
     *   1. POST /extract-pdf-text  → {text, page_count, extraction_method, message}
     *   2. If text found → POST /summarize with a synthetic record containing the PDF text
     *   3. If no text (image PDF) → return informative fallback
     *
     * @param filePath   Absolute path of the uploaded PDF on the server filesystem
     * @param recordId   ID of the medical record (for logging)
     * @param recordTitle Title of the record (included in summary prompt)
     * @return Map with keys: summary, aiPowered, pdfPageCount, extractionMethod, message
     */
    public Map<String, Object> summarizePdf(String filePath, Long recordId, String recordTitle) {
        // Step 1: Extract PDF text
        Map<String, Object> extractResult = callExtractPdfText(filePath, recordId);
        String extractionMethod = (String) extractResult.getOrDefault("extraction_method", "error");
        String extractedText    = (String) extractResult.getOrDefault("text", "");
        int pageCount           = (int)    extractResult.getOrDefault("page_count", 0);
        String extractMessage   = (String) extractResult.getOrDefault("message", "");

        if ("error".equals(extractionMethod) || extractedText.isBlank()) {
            // Scanned PDF or extraction failure
            Map<String, Object> result = new HashMap<>();
            result.put("summary", extractMessage.isBlank()
                ? "Could not extract text from this PDF. It may be scanned/image-based."
                : extractMessage);
            result.put("aiPowered", false);
            result.put("pdfPageCount", pageCount);
            result.put("extractionMethod", extractionMethod);
            result.put("message", extractMessage);
            return result;
        }

        // Step 2: Summarize extracted text via Gemini
        List<Map<String, Object>> syntheticRecords = List.of(Map.of(
            "id",              recordId,
            "title",           recordTitle != null ? recordTitle : "Medical Document",
            "category",        "PDF_DOCUMENT",
            "uploadTimestamp", java.time.LocalDateTime.now().toString(),
            "content",         extractedText
        ));

        Map<String, Object> summaryResult = summarizeRecords(syntheticRecords);

        Map<String, Object> result = new HashMap<>(summaryResult);
        result.put("pdfPageCount", pageCount);
        result.put("extractionMethod", extractionMethod);
        result.put("message", "Summary generated from PDF text (" + pageCount + " page(s)).");
        return result;
    }

    private Map<String, Object> callExtractPdfText(String filePath, Long recordId) {
        try {
            String url = aiServiceUrl + "/extract-pdf-text";

            Map<String, Object> body = new HashMap<>();
            body.put("file_path", filePath);
            body.put("record_id", recordId);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response = (ResponseEntity<Map<String, Object>>)
                (ResponseEntity<?>) restTemplate.exchange(url, HttpMethod.POST, entity, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return new HashMap<>(response.getBody());
            }
        } catch (RestClientException e) {
            log.warn("PDF extraction service unavailable: {}. Returning error result.", e.getMessage());
        }
        Map<String, Object> fallback = new HashMap<>();
        fallback.put("text", "");
        fallback.put("page_count", 0);
        fallback.put("extraction_method", "error");
        fallback.put("message", "AI service unavailable — PDF text could not be extracted.");
        return fallback;
    }

    // ─── Private Helpers ──────────────────────────────────────────────────────

    /**
     * Fallback map when the summarization service is unreachable.
     * Returns a structured summary without AI.
     */
    private Map<String, Object> fallbackSummaryMap(List<Map<String, Object>> records) {
        if (records.isEmpty()) {
            return Map.of(
                "summary", "No medical records found for this patient.",
                "recordCount", 0,
                "aiPowered", false
            );
        }

        // Group by category
        Map<Object, Long> categoryCounts = records.stream()
            .collect(java.util.stream.Collectors.groupingBy(
                r -> r.getOrDefault("category", "UNKNOWN"),
                java.util.stream.Collectors.counting()
            ));

        StringBuilder sb = new StringBuilder();
        sb.append("[SUMMARY] MEDICAL HISTORY SUMMARY (Rule-based -- AI service offline)\n");
        sb.append("-".repeat(55)).append("\n");
        sb.append("Total records: ").append(records.size()).append("\n\n");
        sb.append("Records by category:\n");
        categoryCounts.forEach((cat, count) ->
            sb.append("  - ").append(String.valueOf(cat).replace("_", " "))
              .append(": ").append(count).append(" record(s)\n")
        );
        sb.append("\n[INFO] Start the Python AI service to enable Gemini-powered summarization.");

        Map<String, Object> result = new HashMap<>();
        result.put("summary", sb.toString());
        result.put("recordCount", records.size());
        result.put("aiPowered", false);
        return result;
    }
}
