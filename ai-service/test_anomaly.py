"""
test_anomaly.py — Standalone test for Isolation Forest anomaly detection.
Run with: python test_anomaly.py  (from ai-service directory)
"""
import sys, os
sys.path.insert(0, os.path.dirname(__file__))

from services.anomaly_service import get_model_metrics, detect_anomalies
from datetime import datetime, timedelta

def main():
    # ── 1. Model metrics ─────────────────────────────────────────────────
    metrics = get_model_metrics()
    print("=" * 55)
    print("   ISOLATION FOREST — SYNTHETIC BENCHMARK RESULTS")
    print("=" * 55)
    print(f"  Algorithm    : {metrics['algorithm']}")
    print(f"  N-estimators : {metrics['n_estimators']}")
    print(f"  Contamination: {metrics['contamination']} (5% expected anomaly rate)")
    print(f"  Train samples: {metrics['training_samples']} synthetic normal windows")
    print()
    print(f"  PRECISION  : {metrics['eval_precision']:.4f}  ({metrics['eval_precision']*100:.1f}%)")
    print(f"  RECALL     : {metrics['eval_recall']:.4f}  ({metrics['eval_recall']*100:.1f}%)")
    print(f"  F1 SCORE   : {metrics['eval_f1']:.4f}  ({metrics['eval_f1']*100:.1f}%)")
    print()
    print("  Eval set: 300 normal + 60 anomaly windows (held-out)")
    print("  Features:", ", ".join(metrics['features']))
    print("=" * 55)

    # ── 2. Inject synthetic audit events ─────────────────────────────────
    now = datetime.now()
    events = []

    # Normal doctor — 3 accesses in last hour
    for i in range(3):
        events.append({
            "actorUsername": "dr_normal",
            "timestamp": (now - timedelta(minutes=i*15)).isoformat(),
            "actionType": "RECORD_ACCESS_GRANTED",
            "outcome": "SUCCESS",
            "isBreakGlass": False,
            "targetUser": f"patient_{i}"
        })

    # Anomaly 1: bulk access (35 records/hr)
    for i in range(35):
        events.append({
            "actorUsername": "dr_bulk_access",
            "timestamp": (now - timedelta(minutes=i)).isoformat(),
            "actionType": "RECORD_ACCESS_GRANTED",
            "outcome": "SUCCESS",
            "isBreakGlass": False,
            "targetUser": f"patient_{i % 15}"
        })

    # Anomaly 2: high denial rate
    for i in range(18):
        events.append({
            "actorUsername": "brute_forcer",
            "timestamp": (now - timedelta(minutes=i*2)).isoformat(),
            "actionType": "RECORD_ACCESS_DENIED",
            "outcome": "DENIED",
            "isBreakGlass": False,
            "targetUser": f"patient_{i}"
        })

    # Anomaly 3: break-glass spam
    for i in range(8):
        events.append({
            "actorUsername": "break_glass_spammer",
            "timestamp": (now - timedelta(minutes=i*5)).isoformat(),
            "actionType": "BREAK_GLASS_ACCESS",
            "outcome": "SUCCESS",
            "isBreakGlass": True,
            "targetUser": f"patient_{i}"
        })

    print()
    print("=" * 55)
    print("   DETECTION ON INJECTED SYNTHETIC EVENTS")
    print("=" * 55)
    result = detect_anomalies(events)
    print(f"  Events analyzed  : {result['events_analyzed']}")
    print(f"  Actors analyzed  : {result['actors_analyzed']}")
    print(f"  Anomalies found  : {len(result['flags'])}")
    print(f"  Risk score       : {result['risk_score']}/100")
    print(f"  Anomalies detected: {result['anomalies_detected']}")
    print()

    for flag in result['flags']:
        sev = flag['severity']
        actor = flag['actor']
        score = flag['anomaly_score']
        desc = flag['description']
        feats = flag.get('features', {})
        print(f"  [{sev}] Actor: {actor}")
        print(f"    Anomaly score: {score}")
        print(f"    {desc[:100]}")
        print(f"    access={feats.get('access_count','?')}  denials={feats.get('denial_count','?')}  "
              f"bg={feats.get('break_glass_count','?')}  patients={feats.get('unique_patients','?')}")
        print()

    print("=" * 55)
    print("  TEST COMPLETE")
    print("=" * 55)

if __name__ == "__main__":
    main()
