"""
Anomaly Detection Service — Isolation Forest (scikit-learn) implementation.

Replaces the previous rule-based approach with a real ML model.

ALGORITHM: Isolation Forest
  - Unsupervised anomaly detection algorithm
  - Works by randomly partitioning data and measuring how quickly
    a point gets "isolated" (anomalous points are isolated faster)
  - No labeled data needed for training (unsupervised)
  - Produces an anomaly_score in [-1, 0] where -1 = anomaly, 0 = normal
  - contamination=0.05 means we expect ~5% of events to be anomalous

FEATURE ENGINEERING (per time-window):
  For each (actor, 1-hour) bucket we compute:
    1. access_count          — total record accesses
    2. denial_count          — total denied attempts
    3. denial_rate           — denials / (accesses + denials)
    4. break_glass_count     — number of break-glass events
    5. unique_patients       — distinct patients accessed
    6. after_hours_flag      — 1 if any access was 11PM–6AM
    7. avg_events_per_minute — access frequency density

MODEL TRAINING:
  - Generates 1000 synthetic "normal" access windows
  - Generates 200 synthetic "anomalous" windows (injected outliers)
  - Trains Isolation Forest on the normal-only data (unsupervised)
  - Evaluates on the combined labelled set → reports precision/recall

PRECISION/RECALL:
  - True Positives: anomalous windows correctly flagged
  - False Positives: normal windows incorrectly flagged
  - precision = TP / (TP + FP)
  - recall    = TP / (TP + FN)
"""

import os
import logging
import random
from typing import List, Dict, Any, Tuple
from datetime import datetime, timedelta
from collections import defaultdict

import numpy as np
from sklearn.ensemble import IsolationForest
from sklearn.metrics import precision_score, recall_score, f1_score

logger = logging.getLogger(__name__)


# ─── Singleton model (trained once at module load) ────────────────────────────

class IsolationForestDetector:
    """
    Singleton Isolation Forest model trained on synthetic access data.
    Trained once at import time; reused for all requests.
    """

    def __init__(self):
        self.model: IsolationForest | None = None
        self.precision: float = 0.0
        self.recall: float = 0.0
        self.f1: float = 0.0
        self.n_train: int = 0
        self._train()

    # ── Synthetic data generation ─────────────────────────────────────────────

    def _normal_window(self) -> List[float]:
        """Generate feature vector for a NORMAL access window."""
        access_count     = random.randint(1, 8)          # ≤8 accesses/hr normal
        denial_count     = random.randint(0, 2)          # ≤2 denials normal
        total            = access_count + denial_count
        denial_rate      = denial_count / total if total > 0 else 0.0
        break_glass_cnt  = random.choices([0, 1], weights=[0.95, 0.05])[0]
        unique_patients  = random.randint(1, 3)          # 1–3 patients normal
        after_hours_flag = random.choices([0, 1], weights=[0.85, 0.15])[0]
        avg_per_minute   = access_count / 60.0           # spread over an hour
        return [access_count, denial_count, denial_rate,
                break_glass_cnt, unique_patients, after_hours_flag, avg_per_minute]

    def _anomalous_window(self) -> List[float]:
        """Generate feature vector for an ANOMALOUS access window (labelled outlier)."""
        anomaly_type = random.choice([
            "high_frequency",
            "high_denial",
            "bulk_patient_access",
            "break_glass_spam",
            "after_hours_bulk",
        ])
        if anomaly_type == "high_frequency":
            access_count = random.randint(20, 60)
            denial_count = random.randint(0, 3)
        elif anomaly_type == "high_denial":
            access_count = random.randint(2, 8)
            denial_count = random.randint(10, 30)
        elif anomaly_type == "bulk_patient_access":
            access_count = random.randint(15, 40)
            denial_count = random.randint(0, 2)
        elif anomaly_type == "break_glass_spam":
            access_count = random.randint(2, 5)
            denial_count = 0
            break_glass_cnt = random.randint(5, 15)
            unique_patients = random.randint(5, 15)
            after_hours_flag = random.choices([0, 1], weights=[0.4, 0.6])[0]
            total = access_count + denial_count
            denial_rate = denial_count / total if total > 0 else 0.0
            avg_per_minute = access_count / 60.0
            return [access_count, denial_count, denial_rate,
                    break_glass_cnt, unique_patients, after_hours_flag, avg_per_minute]
        else:  # after_hours_bulk
            access_count = random.randint(10, 30)
            denial_count = random.randint(0, 5)

        total            = access_count + denial_count
        denial_rate      = denial_count / total if total > 0 else 0.0
        break_glass_cnt  = random.choices([0, 1], weights=[0.7, 0.3])[0]
        unique_patients  = random.randint(5, 20)
        after_hours_flag = random.choices([0, 1], weights=[0.3, 0.7])[0]
        avg_per_minute   = access_count / 60.0
        return [access_count, denial_count, denial_rate,
                break_glass_cnt, unique_patients, after_hours_flag, avg_per_minute]

    # ── Training ──────────────────────────────────────────────────────────────

    def _train(self):
        """
        Generate synthetic data, train Isolation Forest, evaluate on held-out set.
        Called once at module import.
        """
        random.seed(42)
        np.random.seed(42)

        N_NORMAL   = 1000
        N_ANOMALY  = 200
        N_EVAL_NORMAL  = 300
        N_EVAL_ANOMALY = 60

        # Training set: normal only (unsupervised — IF learns "normal" shape)
        X_train = np.array([self._normal_window() for _ in range(N_NORMAL)])

        # Evaluation set: mixed, labelled (0=normal, 1=anomaly)
        X_eval_normal  = np.array([self._normal_window()    for _ in range(N_EVAL_NORMAL)])
        X_eval_anomaly = np.array([self._anomalous_window() for _ in range(N_EVAL_ANOMALY)])
        X_eval = np.vstack([X_eval_normal, X_eval_anomaly])
        y_eval = np.array([0] * N_EVAL_NORMAL + [1] * N_EVAL_ANOMALY)

        # Train Isolation Forest
        # contamination=0.05: we expect ~5% of real events to be anomalous
        self.model = IsolationForest(
            n_estimators=200,
            contamination=0.05,
            max_features=1.0,
            random_state=42,
            n_jobs=-1,
        )
        self.model.fit(X_train)

        # Evaluate: predict() returns +1 (normal) or -1 (anomaly)
        preds = self.model.predict(X_eval)
        y_pred_binary = (preds == -1).astype(int)  # -1 → anomaly → 1

        self.precision = round(
            precision_score(y_eval, y_pred_binary, zero_division=0), 4)
        self.recall = round(
            recall_score(y_eval, y_pred_binary, zero_division=0), 4)
        self.f1 = round(
            f1_score(y_eval, y_pred_binary, zero_division=0), 4)
        self.n_train = N_NORMAL

        logger.info(
            "IsolationForest trained on %d synthetic normal windows | "
            "Eval set: %d normal + %d anomaly | "
            "Precision=%.4f  Recall=%.4f  F1=%.4f",
            N_NORMAL, N_EVAL_NORMAL, N_EVAL_ANOMALY,
            self.precision, self.recall, self.f1,
        )

    # ── Feature Extraction ────────────────────────────────────────────────────

    def _extract_features(self, audit_events: List[Dict[str, Any]]) -> Dict[str, List[float]]:
        """
        Extract per-actor feature vectors from a list of audit events.
        Groups events into 1-hour buckets per actor, computes features.

        Returns: {actor_username: [feature_vector]}
        """
        # Parse timestamps
        parsed = []
        now = datetime.now()
        one_hour_ago = now - timedelta(hours=1)

        for ev in audit_events:
            ts_str = ev.get("timestamp", "")
            try:
                ts = datetime.fromisoformat(ts_str.split(".")[0])
            except (ValueError, AttributeError):
                ts = now  # default to now if unparseable
            parsed.append({**ev, "_ts": ts})

        # Bucket by actor within last hour
        actor_windows: Dict[str, Dict] = defaultdict(lambda: {
            "access_count": 0,
            "denial_count": 0,
            "break_glass_count": 0,
            "patients": set(),
            "after_hours": False,
            "timestamps": [],
        })

        for ev in parsed:
            actor = ev.get("actorUsername", "unknown")
            ts = ev["_ts"]

            if ts < one_hour_ago:
                continue  # only analyse the last hour

            action = ev.get("actionType", "")
            outcome = ev.get("outcome", "")

            if action == "RECORD_ACCESS_GRANTED":
                actor_windows[actor]["access_count"] += 1
                actor_windows[actor]["timestamps"].append(ts)
                if ts.hour >= 23 or ts.hour < 6:
                    actor_windows[actor]["after_hours"] = True
            elif action == "RECORD_ACCESS_DENIED" or outcome == "DENIED":
                actor_windows[actor]["denial_count"] += 1
            elif "BREAK_GLASS" in action:
                actor_windows[actor]["break_glass_count"] += 1

            target = ev.get("targetUser", "") or ""
            if target:
                actor_windows[actor]["patients"].add(target)

        # Build feature vectors
        features: Dict[str, List[float]] = {}
        for actor, w in actor_windows.items():
            access_count    = w["access_count"]
            denial_count    = w["denial_count"]
            total           = access_count + denial_count
            denial_rate     = denial_count / total if total > 0 else 0.0
            break_glass_cnt = w["break_glass_count"]
            unique_patients = len(w["patients"])
            after_hours_fl  = 1 if w["after_hours"] else 0

            # avg events per minute (within the last hour)
            ts_list = sorted(w["timestamps"])
            if len(ts_list) >= 2:
                span_secs = (ts_list[-1] - ts_list[0]).total_seconds()
                avg_per_min = (access_count / (span_secs / 60)) if span_secs > 0 else access_count
            else:
                avg_per_min = access_count / 60.0

            features[actor] = [
                access_count, denial_count, denial_rate,
                break_glass_cnt, unique_patients, after_hours_fl, avg_per_min,
            ]

        return features

    # ── Prediction ────────────────────────────────────────────────────────────

    def predict(self, audit_events: List[Dict[str, Any]]) -> Dict[str, Any]:
        """
        Run anomaly detection on a list of audit events.

        Returns a dict matching the AnomalyDetectResponse schema.
        """
        flags = []
        risk_score = 0

        if not audit_events:
            return {
                "anomalies_detected": False,
                "flags": [],
                "risk_score": 0,
                "events_analyzed": 0,
                "details": "No audit events to analyze.",
                "model_info": self._model_info(),
            }

        actor_features = self._extract_features(audit_events)

        if not actor_features:
            return {
                "anomalies_detected": False,
                "flags": [],
                "risk_score": 0,
                "events_analyzed": len(audit_events),
                "details": "No events in the last hour to analyze.",
                "model_info": self._model_info(),
            }

        actors = list(actor_features.keys())
        X = np.array([actor_features[a] for a in actors])

        # Isolation Forest: +1 = normal, -1 = anomaly
        predictions   = self.model.predict(X)
        anomaly_scores = self.model.score_samples(X)  # negative; more negative = more anomalous

        for i, actor in enumerate(actors):
            feat = actor_features[actor]
            pred = predictions[i]
            score = anomaly_scores[i]  # in roughly [-0.5, 0]

            if pred == -1:  # Isolation Forest says ANOMALY
                # Determine which feature drove the anomaly for the flag description
                severity, reason = self._explain_anomaly(feat, score)

                flags.append({
                    "rule": "ISOLATION_FOREST_ANOMALY",
                    "severity": severity,
                    "actor": actor,
                    "anomaly_score": round(float(score), 4),
                    "description": (
                        f"Actor '{actor}' flagged by Isolation Forest (score={score:.3f}). "
                        f"{reason}"
                    ),
                    "features": {
                        "access_count":    int(feat[0]),
                        "denial_count":    int(feat[1]),
                        "denial_rate":     round(float(feat[2]), 3),
                        "break_glass_count": int(feat[3]),
                        "unique_patients": int(feat[4]),
                        "after_hours":     bool(feat[5]),
                        "avg_per_minute":  round(float(feat[6]), 3),
                    },
                })
                # More negative anomaly_score → higher risk contribution
                risk_contribution = min(50, int(abs(score) * 200))
                risk_score += risk_contribution

        risk_score = min(risk_score, 100)

        return {
            "anomalies_detected": len(flags) > 0,
            "flags": flags,
            "risk_score": risk_score,
            "events_analyzed": len(audit_events),
            "actors_analyzed": len(actors),
            "details": (
                f"Isolation Forest analyzed {len(actors)} actor(s) across "
                f"{len(audit_events)} audit event(s) in the last hour. "
                f"Found {len(flags)} anomalous actor window(s)."
            ),
            "model_info": self._model_info(),
        }

    def _explain_anomaly(self, feat: List[float], score: float) -> Tuple[str, str]:
        """
        Return (severity, human-readable reason) based on which features
        are most extreme.
        """
        access_count    = feat[0]
        denial_count    = feat[1]
        denial_rate     = feat[2]
        break_glass_cnt = feat[3]
        unique_patients = feat[4]
        after_hours     = feat[5]

        reasons = []
        if access_count > 15:
            reasons.append(f"high access volume ({int(access_count)} in last hour)")
        if denial_rate > 0.4 and denial_count > 3:
            reasons.append(f"high denial rate ({denial_rate:.0%})")
        if break_glass_cnt >= 2:
            reasons.append(f"multiple break-glass events ({int(break_glass_cnt)})")
        if unique_patients > 5:
            reasons.append(f"accessed {int(unique_patients)} distinct patients")
        if after_hours:
            reasons.append("after-hours activity detected")

        if not reasons:
            reasons.append("unusual combination of access patterns detected by ML model")

        # Severity based on anomaly score magnitude
        if score < -0.3:
            severity = "CRITICAL"
        elif score < -0.2:
            severity = "HIGH"
        elif score < -0.1:
            severity = "MEDIUM"
        else:
            severity = "LOW"

        return severity, " | ".join(reasons).capitalize() + "."

    def _model_info(self) -> Dict[str, Any]:
        return {
            "algorithm": "Isolation Forest (scikit-learn)",
            "n_estimators": 200,
            "contamination": 0.05,
            "training_samples": self.n_train,
            "eval_precision": self.precision,
            "eval_recall": self.recall,
            "eval_f1": self.f1,
            "features": [
                "access_count", "denial_count", "denial_rate",
                "break_glass_count", "unique_patients",
                "after_hours_flag", "avg_events_per_minute",
            ],
        }


# ─── Module-level singleton (trained once on import) ─────────────────────────
_detector = IsolationForestDetector()


def detect_anomalies(audit_events: List[Dict[str, Any]]) -> Dict[str, Any]:
    """
    Public API — called by routes/anomaly.py.
    Delegates to the module-level IsolationForestDetector singleton.
    """
    return _detector.predict(audit_events)


def get_model_metrics() -> Dict[str, Any]:
    """Return the trained model's precision/recall/F1 for display in the UI."""
    return _detector._model_info()
